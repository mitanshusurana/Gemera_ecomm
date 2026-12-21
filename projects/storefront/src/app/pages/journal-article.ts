import { ChangeDetectionStrategy, Component, RESPONSE_INIT, computed, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { HttpErrorResponse } from '@angular/common/http';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { catchError, map, of, switchMap, tap } from 'rxjs';
import {
  JournalArticle,
  JournalSection,
  JournalService,
  JournalSummary,
  journalWordCount,
  normaliseJournalSlug,
  parseJournalBody,
} from '../services/journal.service';
import { SeoService } from '../services/seo.service';

/** How many other guides are offered at the foot of an article. */
const MORE_GUIDES = 3;

/**
 * loading: the guide is being fetched. ready: it is on screen.
 * missing: the API has no published guide for this slug.
 * failed: the API could not be reached or answered with an error.
 */
type ArticleStatus = 'loading' | 'ready' | 'missing' | 'failed';

@Component({
  selector: 'app-journal-article',
  standalone: true,
  imports: [CommonModule, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <!-- APPLE DESIGN SYSTEM: JOURNAL ARTICLE (DESIGN.md) -->
    <div class="min-h-screen bg-white font-sans text-[#1d1d1f]">

      <!-- Loading -->
      <section *ngIf="status() === 'loading'" class="max-w-[640px] mx-auto px-6 py-24 text-center">
        <span class="text-xs uppercase tracking-[0.2em] font-semibold text-[#D4AF37] mb-3 block">The Caratloop Journal</span>
        <p class="text-sm text-[#6e6e73] leading-relaxed">Loading the guide...</p>
      </section>

      <ng-container *ngIf="status() === 'ready' && article() as a">
        <!-- Article header -->
        <section class="bg-[#f5f5f7] border-b border-[#e0e0e0] py-12 md:py-16 px-6">
          <div class="max-w-[720px] mx-auto">
            <a routerLink="/journal" class="text-xs font-medium text-[#D4AF37] hover:underline inline-block mb-6">&larr; The Caratloop Journal</a>
            <p *ngIf="a.topic" class="text-xs uppercase tracking-[0.2em] font-semibold text-[#D4AF37] mb-3">{{ a.topic }}</p>
            <h1 class="font-display font-semibold text-3xl sm:text-4xl md:text-5xl text-[#1d1d1f] tracking-tight leading-tight mb-4">
              {{ a.title }}
            </h1>
            <p *ngIf="a.summary" class="text-base sm:text-lg text-[#6e6e73] leading-relaxed">{{ a.summary }}</p>
            <p class="text-xs text-[#7a7a7a] mt-5">{{ a.readingMinutes }} min read</p>
          </div>
        </section>

        <!-- Body -->
        <article class="max-w-[720px] mx-auto px-6 py-10 md:py-14">
          <!-- The body is plain text split into headings and paragraphs: interpolation only, never innerHTML. -->
          <section *ngFor="let section of sections()" class="mb-10">
            <h2 *ngIf="section.heading" class="font-display font-semibold text-xl sm:text-2xl text-[#1d1d1f] tracking-tight mb-4">{{ section.heading }}</h2>
            <p *ngFor="let paragraph of section.paragraphs" class="text-[16px] sm:text-[17px] text-[#333333] leading-[1.65] mb-4">
              {{ paragraph }}
            </p>
          </section>

          <p class="text-xs text-[#7a7a7a] leading-relaxed border-t border-[#e0e0e0] pt-6">
            This guide is general information. It is not a valuation of any stone and not astrological advice.
          </p>

          <!-- Call to action -->
          <aside class="mt-10 bg-[#f5f5f7] border border-[#e0e0e0] rounded-[18px] p-6 sm:p-8 text-center">
            <h2 class="font-display font-semibold text-xl sm:text-2xl text-[#1d1d1f] tracking-tight mb-2">Looking for a stone?</h2>
            <p class="text-sm text-[#6e6e73] leading-relaxed mb-5">
              See the gemstones we have in stock. We can arrange any lab certification you need.
            </p>
            <a routerLink="/products" class="btn-apple-pill w-full sm:w-auto">Browse gemstones</a>
          </aside>
        </article>

        <!-- More guides -->
        <section *ngIf="more().length > 0" class="bg-[#fafafc] border-t border-[#e0e0e0] py-12 px-4 sm:px-6 md:px-12" aria-label="More guides">
          <div class="max-w-[1100px] mx-auto">
            <div class="flex items-baseline justify-between gap-4 mb-6">
              <h2 class="font-display font-semibold text-xl sm:text-2xl text-[#1d1d1f] tracking-tight">More guides</h2>
              <a routerLink="/journal" class="text-xs font-semibold text-[#D4AF37] hover:underline whitespace-nowrap">All guides &rarr;</a>
            </div>
            <div class="grid grid-cols-1 md:grid-cols-3 gap-5">
              <a
                *ngFor="let other of more()"
                [routerLink]="['/journal', other.slug]"
                class="store-utility-card active-press group"
              >
                <div>
                  <p *ngIf="other.topic" class="text-xs uppercase tracking-[0.15em] font-semibold text-[#D4AF37] mb-2">{{ other.topic }}</p>
                  <h3 class="font-sans font-semibold text-base text-[#1d1d1f] leading-snug group-hover:text-[#D4AF37] transition-colors">{{ other.title }}</h3>
                </div>
                <span class="text-xs text-[#7a7a7a] mt-4">{{ other.readingMinutes }} min read</span>
              </a>
            </div>
          </div>
        </section>
      </ng-container>

      <!-- Unknown slug, a draft, or a guide that could not be loaded -->
      <section *ngIf="status() === 'missing' || status() === 'failed'" class="max-w-[640px] mx-auto px-6 py-24 text-center">
        <span class="text-xs uppercase tracking-[0.2em] font-semibold text-[#D4AF37] mb-3 block">The Caratloop Journal</span>
        <h1 class="font-display font-semibold text-3xl sm:text-4xl text-[#1d1d1f] tracking-tight mb-4">
          {{ status() === 'failed' ? 'We could not load that guide.' : 'We could not find that guide.' }}
        </h1>
        <p class="text-sm text-[#6e6e73] leading-relaxed mb-8">
          {{ status() === 'failed' ? 'Please try again in a moment.' : 'The link may be out of date.' }}
          All of our buying guides are listed in the Journal.
        </p>
        <div class="flex flex-col sm:flex-row items-center justify-center gap-3">
          <a routerLink="/journal" class="btn-apple-pill w-full sm:w-auto">Back to the Journal</a>
          <a routerLink="/products" class="btn-outline w-full sm:w-auto">Browse gemstones</a>
        </div>
      </section>
    </div>
  `,
})
export class JournalArticleComponent {
  private route = inject(ActivatedRoute);
  private seo = inject(SeoService);
  private journal = inject(JournalService);
  /** Present only while the server renders the page; lets an unknown slug answer 404. */
  private responseInit = inject(RESPONSE_INIT, { optional: true });

  status = signal<ArticleStatus>('loading');
  article = signal<JournalArticle | null>(null);
  /** The body split into headings and paragraphs (format: see journal.service.ts). */
  sections = computed<JournalSection[]>(() => parseJournalBody(this.article()?.body));
  /** Every published guide, for the "More guides" cards; stays empty when the list cannot be read. */
  private guides = signal<JournalSummary[]>([]);

  /** The next few guides after this one, wrapping round, so every article links onward. */
  more = computed(() => {
    const current = this.article();
    const all = this.guides();
    if (!current || all.length === 0) return [];
    const index = all.findIndex((a) => a.slug === current.slug);
    const others: JournalSummary[] = [];
    for (let step = 1; step <= all.length && others.length < MORE_GUIDES; step++) {
      const candidate = all[(index + step + all.length) % all.length];
      if (candidate.slug !== current.slug) others.push(candidate);
    }
    return others;
  });

  constructor() {
    this.journal
      .listArticles()
      .pipe(
        catchError(() => of<JournalSummary[]>([])),
        takeUntilDestroyed(),
      )
      .subscribe((guides) => this.guides.set(guides));

    // The component is reused when one article links to another, so follow the
    // slug instead of reading it once.
    this.route.paramMap
      .pipe(
        map((params) => normaliseJournalSlug(params.get('slug'))),
        tap(() => {
          this.status.set('loading');
          this.article.set(null);
        }),
        switchMap((slug) => {
          // A slug the API could never hold is unknown without asking.
          if (!slug) return of<JournalArticle | 'missing' | 'failed'>('missing');
          return this.journal.getArticle(slug).pipe(
            catchError((error: unknown) =>
              of<JournalArticle | 'missing' | 'failed'>(
                error instanceof HttpErrorResponse && error.status === 404 ? 'missing' : 'failed',
              ),
            ),
          );
        }),
        takeUntilDestroyed(),
      )
      .subscribe((result) => {
        if (result === 'missing' || result === 'failed' || !result) {
          this.describeMissing(result === 'failed');
          this.status.set(result === 'failed' ? 'failed' : 'missing');
          return;
        }
        this.article.set(result);
        this.status.set('ready');
        this.describe(result);
      });
  }

  private describe(article: JournalArticle): void {
    const origin = this.seo.siteOrigin();
    const url = `${origin}/journal/${article.slug}`;
    // The summary is optional in the Admin; the title stands in for it.
    const description = article.summary || article.title;
    this.seo.updateTags({
      title: `${article.title} | Caratloop Journal`,
      description,
      url,
      type: 'article',
    });
    const organization = { '@type': 'Organization', name: 'Caratloop', url: origin };
    // No datePublished or dateModified: the guides carry no dates and none is invented here.
    this.seo.setJsonLd({
      '@context': 'https://schema.org',
      '@type': 'Article',
      headline: article.title,
      description,
      ...(article.topic ? { articleSection: article.topic } : {}),
      wordCount: journalWordCount(this.sections()),
      inLanguage: 'en-IN',
      author: organization,
      publisher: organization,
      mainEntityOfPage: { '@type': 'WebPage', '@id': url },
    });
    this.seo.setJsonLd(
      {
        '@context': 'https://schema.org',
        '@type': 'BreadcrumbList',
        itemListElement: [
          { '@type': 'ListItem', position: 1, name: 'Home', item: `${origin}/` },
          { '@type': 'ListItem', position: 2, name: 'Journal', item: `${origin}/journal` },
          { '@type': 'ListItem', position: 3, name: article.title, item: url },
        ],
      },
      'breadcrumb',
    );
  }

  /**
   * No guide to show. An unknown slug answers 404 when rendered on the server.
   * When the API itself failed the page answers 503 instead, so a search
   * engine does not drop a real guide because of a passing fault.
   */
  private describeMissing(failed: boolean): void {
    this.seo.updateTags({
      title: 'Guide not found | Caratloop Journal',
      description: 'This guide is not available. See all gemstone buying guides in the Caratloop Journal.',
      url: `${this.seo.siteOrigin()}/journal`,
    });
    if (this.responseInit) {
      this.responseInit.status = failed ? 503 : 404;
    }
  }
}
