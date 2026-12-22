import { Injectable, PLATFORM_ID, REQUEST, inject, RendererFactory2 } from '@angular/core';
import { Meta, Title } from '@angular/platform-browser';
import { DOCUMENT, isPlatformBrowser } from '@angular/common';
import { NavigationStart, Router } from '@angular/router';
import { filter } from 'rxjs/operators';
import { SettingService } from './setting.service';

/** Last resort only: used when neither a setting, the browser nor the server request gives an address. */
export const DEFAULT_SITE_ORIGIN = 'https://www.caratloop.com';

/** Meta tags that only make sense on a product page; removed on every navigation. */
const PRODUCT_META_PROPERTIES = ['product:price:amount', 'product:price:currency'];

/**
 * Title and description by path, applied as a navigation starts. A page that knows more (a stone, a
 * category, a guide) replaces them with updateTags(). Without this, a page that sets nothing kept the
 * title of the page visited before it.
 */
const PAGE_TAGS: Record<string, { title: string; description: string }> = {
  '/': { title: 'Caratloop | Natural Gemstones from Jaipur', description: 'Natural yellow sapphire, emerald, ruby and blue sapphire from Jaipur, with photos, weight in carat and ratti, price and treatment. Jewellery made to order.' },
  '/custom-design': { title: 'Custom Jewellery Made to Order in Jaipur | Caratloop', description: 'Send us a photo, a drawing or an idea. We design the ring, pendant or earrings around your stone and make it in Jaipur.' },
  '/gift-card': { title: 'Jewellery Gift Card | Caratloop', description: 'A Caratloop gift card, sent by e-mail and used at checkout on gemstones and jewellery.' },
  '/treasure': { title: 'Treasure Savings Plan for Jewellery | Caratloop', description: 'Save for jewellery with a monthly instalment and use the balance on a piece from Caratloop.' },
  '/stores': { title: 'Our Shops | Caratloop, Jaipur', description: 'Where to visit Caratloop, opening hours and directions.' },
  '/contact': { title: 'Contact Caratloop, Jaipur | WhatsApp, Phone, E-mail', description: 'Ask about a stone, a custom piece or an order. Message us on WhatsApp, call or write.' },
  '/repairs': { title: 'Jewellery Repair, Resizing and Polishing | Caratloop, Jaipur', description: 'Request a repair, resizing, resetting or polishing, get an estimate and follow the job online.' },
  '/rfq': { title: 'Trade Enquiry: Gemstones and Jewellery | Caratloop, Jaipur', description: 'For jewellers, designers and resellers: tell us the stones, sizes and quantities you need and get a quote.' },
  '/verify-certificate': { title: 'Look Up a Certificate | Caratloop', description: 'Enter the report number of a certificate that came with a Caratloop piece to see its record.' },
  '/track-order': { title: 'Track Your Order | Caratloop', description: 'See where your Caratloop order is.' },
  '/login': { title: 'Sign In | Caratloop', description: 'Sign in to your Caratloop account.' },
  '/cart': { title: 'Your Bag | Caratloop', description: 'The pieces in your bag.' },
  '/checkout': { title: 'Checkout | Caratloop', description: 'Complete your order.' },
};

@Injectable({
  providedIn: 'root'
})
export class SeoService {
  private meta = inject(Meta);
  private title = inject(Title);
  private document = inject(DOCUMENT);
  private rendererFactory = inject(RendererFactory2);
  private renderer = this.rendererFactory.createRenderer(null, null);
  private settingService = inject(SettingService);
  private router = inject(Router);
  private platformId = inject(PLATFORM_ID);
  private request = inject(REQUEST, { optional: true });

  constructor() {
    // Page-scoped structured data used to persist onto every page visited
    // afterwards because nothing removed it. Clear it as a navigation starts,
    // before the next page's component runs and sets its own.
    // Query-only changes (?category=, ?page=) keep the same component, which
    // does not re-run ngOnInit, so only a change of path clears.
    this.router.events
      .pipe(filter((e): e is NavigationStart => e instanceof NavigationStart))
      .subscribe((e) => {
        const path = pathOf(e.url);
        if (path !== pathOf(this.router.url)) this.clearPageScopedTags();
        const tags = PAGE_TAGS[path];
        if (tags) this.updateTags({ ...tags, url: this.absoluteUrl(path) });
      });
  }

  /**
   * Site origin without a trailing slash: the address the shop is being served
   * from. In the browser that is the page's own origin; during server rendering
   * it is the origin of the incoming request (the server only renders for the
   * hosts in NG_ALLOWED_HOSTS). A `site.baseUrl` setting overrides both.
   * Canonical links, Open Graph tags and structured data are built from it, so
   * they follow the shop to whatever domain it is on.
   */
  siteOrigin(): string {
    const raw = this.settingService.settings()['site.baseUrl'];
    const trimmed = typeof raw === 'string' ? raw.trim().replace(/\/+$/, '') : '';
    if (/^https?:\/\/[^\s/]+$/i.test(trimmed)) return trimmed;
    if (isPlatformBrowser(this.platformId) && typeof window !== 'undefined' && window.location?.origin) {
      return window.location.origin;
    }
    const requestUrl = this.request?.url;
    if (requestUrl) {
      try {
        return new URL(requestUrl).origin;
      } catch {
        // fall through to the default
      }
    }
    return DEFAULT_SITE_ORIGIN;
  }

  /** `/products/1` or `assets/x.jpg` -> `https://origin/...`; already-absolute URLs are returned untouched. */
  absoluteUrl(pathOrUrl: string | undefined | null): string {
    const value = (pathOrUrl ?? '').trim();
    if (!value) return '';
    if (/^(https?:)?\/\//i.test(value) || /^data:/i.test(value)) return value;
    return `${this.siteOrigin()}/${value.replace(/^\/+/, '')}`;
  }

  updateTags(config: { title: string, description: string, image?: string, url?: string, type?: string }) {
    this.title.setTitle(config.title);

    // Standard Meta
    this.meta.updateTag({ name: 'description', content: config.description });

    // Open Graph
    this.meta.updateTag({ property: 'og:title', content: config.title });
    this.meta.updateTag({ property: 'og:description', content: config.description });
    if (config.image) {
        this.meta.updateTag({ property: 'og:image', content: this.absoluteUrl(config.image) });
    }
    if (config.url) {
        this.meta.updateTag({ property: 'og:url', content: config.url });
        this.setCanonicalURL(config.url);
    }
    this.meta.updateTag({ property: 'og:type', content: config.type || 'website' });

    // Twitter
    this.meta.updateTag({ name: 'twitter:card', content: 'summary_large_image' });
    this.meta.updateTag({ name: 'twitter:title', content: config.title });
    this.meta.updateTag({ name: 'twitter:description', content: config.description });
  }

  /** Open Graph product price tags (`og:type` product is set through updateTags' `type`). */
  setProductMeta(price: number | undefined | null, currency = 'INR') {
    if (price === undefined || price === null || !Number.isFinite(Number(price))) {
      this.removeProductMeta();
      return;
    }
    this.meta.updateTag({ property: 'product:price:amount', content: String(price) });
    this.meta.updateTag({ property: 'product:price:currency', content: currency });
  }

  removeProductMeta() {
    for (const property of PRODUCT_META_PROPERTIES) {
      this.meta.removeTag(`property='${property}'`);
    }
  }

  setCanonicalURL(url: string) {
    const head = this.document.getElementsByTagName('head')[0];
    let element: HTMLLinkElement | null = this.document.querySelector(`link[rel='canonical']`);
    if (!element) {
      element = this.renderer.createElement('link');
      this.renderer.setAttribute(element, 'rel', 'canonical');
      this.renderer.appendChild(head, element);
    }
    this.renderer.setAttribute(element, 'href', url);
  }

  /**
   * Writes one JSON-LD block per `key` (`data-seo="<key>"`). The default key
   * keeps existing callers on a single "page" block; product pages add a
   * second "breadcrumb" block, the listing an "itemlist" block.
   */
  setJsonLd(schema: any, key = 'page') {
    const head = this.document.getElementsByTagName('head')[0];
    // Scope to <head> and to our own tag. The unscoped selector matched the
    // Organization schema that app.ts injects into the body, so product
    // schema overwrote it.
    let element: HTMLScriptElement | null = head.querySelector(
      `script[type='application/ld+json'][data-seo='${key}']`,
    );
    if (!element) {
      element = this.renderer.createElement('script');
      this.renderer.setAttribute(element, 'type', 'application/ld+json');
      this.renderer.setAttribute(element, 'data-seo', key);
      this.renderer.appendChild(head, element);
    }
    // `</script>` inside a string value would end the block early.
    this.renderer.setProperty(element, 'text', JSON.stringify(schema).replace(/</g, '\\u003c'));
  }

  private clearPageScopedTags() {
    const head = this.document.getElementsByTagName('head')[0];
    if (!head) return;
    head.querySelectorAll(`script[type='application/ld+json'][data-seo]`).forEach((el) => {
      this.renderer.removeChild(head, el);
    });
    this.removeProductMeta();
  }
}

/** `/products/12?x=1#y` -> `/products/12`. */
function pathOf(url: string): string {
  return (url || '').split(/[?#]/)[0].replace(/\/+$/, '') || '/';
}
