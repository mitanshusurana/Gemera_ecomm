import { join } from 'node:path';
import { existsSync } from 'node:fs';
import express from 'express';

const serverDistFolder = import.meta.dirname;

// Create an initialization promise that will bootstrap the server
let initPromise: Promise<any> | null = null;

async function initServer() {
  if (initPromise) {
    return initPromise;
  }

  initPromise = (async () => {
    // CRITICAL: Load manifests BEFORE importing Angular SSR
    console.log('Initializing Angular SSR application...');

    const appEngineManifestPath = join(serverDistFolder, 'angular-app-engine-manifest.mjs');

    if (!existsSync(appEngineManifestPath)) {
      console.error(`ERROR: App engine manifest not found at ${appEngineManifestPath}`);
      process.exit(1);
    }

    // Hosts this server answers for; filled from NG_ALLOWED_HOSTS below.
    let allowedHosts: string[] = [];

    // Load manifests first, then Angular imports
    try {
      // @ts-ignore
      const appEngineManifest = await import('./angular-app-engine-manifest.mjs');
      // @ts-ignore
      const appManifest = await import('./angular-app-manifest.mjs');

      // Import the manifest setter functions (internal APIs)
      const { ɵsetAngularAppManifest, ɵsetAngularAppEngineManifest } = await import('@angular/ssr');

      // Angular SSR 20.3 refuses any request whose Host header is not in
      // allowedHosts and silently falls back to client-side rendering. The
      // manifest ships with none, so every production request was rendered
      // client-side. The list comes from NG_ALLOWED_HOSTS (comma separated,
      // no scheme or port; "*.example.com" wildcards allowed); localhost is
      // always included for the container health probe.
      allowedHosts = Array.from(new Set([
        'localhost',
        '127.0.0.1',
        ...(process.env['NG_ALLOWED_HOSTS'] ?? '')
          .split(',')
          .map((h) => h.trim().toLowerCase())
          .filter((h) => h.length > 0),
      ]));
      appEngineManifest.default.allowedHosts = allowedHosts;
      appManifest.default.allowedHosts = allowedHosts;
      if (allowedHosts.length === 2) {
        console.warn('NG_ALLOWED_HOSTS is not set; only localhost requests will be server-rendered.');
      }

      // Set the manifests using the proper SSR API
      ɵsetAngularAppManifest(appManifest.default);
      ɵsetAngularAppEngineManifest(appEngineManifest.default);
    } catch (error: any) {
      console.error('Failed to load manifests:', error.message);
      process.exit(1);
    }

    // NOW import Angular after manifests are loaded
    const {
      AngularNodeAppEngine,
      createNodeRequestHandler,
      isMainModule,
      writeResponseToNodeResponse,
    } = await import('@angular/ssr/node');

    const browserDistFolder = join(serverDistFolder, '../browser');

    if (!existsSync(browserDistFolder)) {
      console.error(`ERROR: Browser distribution folder not found at ${browserDistFolder}`);
      process.exit(1);
    }

    const app = express();
    let angularApp: any;

    try {
      // The reverse proxy in front of this server adds X-Forwarded-For,
      // X-Forwarded-Host and X-Forwarded-Proto to every request. Angular SSR
      // trusts only the last two by default and answers a request carrying any
      // other X-Forwarded-* header with the empty client-side shell, so in
      // production no page was rendered on the server: crawlers and link
      // previews saw a page without title, text or product data. Naming the
      // three headers the proxy sets keeps rendering on. The host is still
      // checked against NG_ALLOWED_HOSTS.
      angularApp = new AngularNodeAppEngine({
        trustProxyHeaders: ['x-forwarded-for', 'x-forwarded-host', 'x-forwarded-proto'],
      });
    } catch (error: any) {
      console.error('ERROR: Failed to initialize AngularNodeAppEngine');
      console.error('Details:', error.message);
      process.exit(1);
    }

    /**
     * robots.txt and sitemap.xml. Both are answered here so that crawlers find
     * the sitemap on the host they are crawling: the sitemap is built by the
     * store API, which lives on another host, and a static robots.txt cannot
     * know either address.
     */
    const apiUrl = (process.env['SSR_API_URL'] || process.env['API_URL'] || '').replace(/\/+$/, '');

    app.get('/robots.txt', (req: any, res: any) => {
      const host = String(req.headers.host ?? '').toLowerCase();
      const hostName = host.split(':')[0];
      const lines = [
        'User-agent: *',
        'Allow: /',
        'Disallow: /account/',
        'Disallow: /cart/',
        'Disallow: /checkout/',
        'Disallow: /admin/',
      ];
      // Only name the sitemap for a host this server is configured to serve,
      // so a forged Host header cannot plant a foreign address in the file.
      if (apiUrl && allowedHosts.includes(hostName)) {
        const local = hostName === 'localhost' || hostName === '127.0.0.1';
        lines.push('', `Sitemap: ${local ? 'http' : 'https'}://${host}/sitemap.xml`);
      }
      res.type('text/plain').set('Cache-Control', 'public, max-age=3600').send(lines.join('\n') + '\n');
    });

    app.get('/sitemap.xml', async (_req: any, res: any) => {
      if (!apiUrl) {
        res.status(404).type('text/plain').send('Not found\n');
        return;
      }
      try {
        const upstream = await fetch(`${apiUrl}/sitemap.xml`, { signal: AbortSignal.timeout(10000) });
        if (!upstream.ok) {
          res.status(502).type('text/plain').send('Sitemap unavailable\n');
          return;
        }
        res.type('application/xml').set('Cache-Control', 'public, max-age=3600').send(await upstream.text());
      } catch (error: any) {
        console.error('Sitemap fetch failed:', error?.message ?? error);
        res.status(502).type('text/plain').send('Sitemap unavailable\n');
      }
    });

    /**
     * Serve static files from /browser
     */
    app.use(
      express.static(browserDistFolder, {
        maxAge: '1y',
        index: false,
        redirect: false,
      }),
    );

    /**
     * Handle all other requests by rendering the Angular application.
     */
    app.use((req: any, res: any, next: any) => {
      try {
        const result = angularApp.handle(req);

        result.then((response: any) => {
          if (response) {
            writeResponseToNodeResponse(response, res);
          } else {
            next();
          }
        }).catch((error: any) => {
          console.error('SSR Error in promise:', error);
          next(error);
        });
      } catch (syncError: any) {
        console.error('SSR Error synchronously:', syncError);
        next(syncError);
      }
    });

    /**
     * Start the server if this module is the main entry point, or it is ran via PM2.
     */
    if (isMainModule(import.meta.url) || process.env['pm_id']) {
      const port = parseInt(process.env['PORT'] || '4000', 10);
      const host = process.env['HOST'] || '0.0.0.0'; // Bind to 0.0.0.0 for Docker
      app.listen(port, host, (error: any) => {
        if (error) {
          throw error;
        }

        console.log(`Node Express server listening on http://${host}:${port}`);
      });
    }

    // We return the actual express app AND the initialized reqHandler factory wrapper so
    // our top-level export proxy can invoke it safely.
    return {
      app,
      reqHandlerFn: createNodeRequestHandler(app)
    };
  })();

  return initPromise;
}

// Automatically trigger initialization process immediately on import so it runs
// before the first request, capturing the isMainModule logic properly.
initServer().catch((err) => {
  console.error('Failed to initialize server', err);
  process.exit(1);
});

/**
 * Request handler used by the Angular CLI (for dev-server and during build) or Firebase Cloud Functions.
 */
export const reqHandler = async (req: any, res: any, next: any) => {
  try {
    const { reqHandlerFn } = await initServer();
    // Use the correctly bound node request handler returned by Angular SSR
    return reqHandlerFn(req, res, next);
  } catch (error) {
    if (next) {
      next(error);
    } else {
      console.error('Critical Error in Angular Node Request Handler', error);
      res.statusCode = 500;
      res.end('Internal Server Error');
    }
  }
};
