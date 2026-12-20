import { ChangeDetectionStrategy, Component, RESPONSE_INIT, computed, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { JOURNAL_ARTICLES, JournalArticle, findJournalArticle, journalWordCount } from '../core/journal-articles';
import { SeoService } from '../services/seo.service';

/** How many other guides are offered at the foot of an article. */
const MORE_GUIDES = 3;

@Component({
  selector: 'app-journal-article',
  standalone: true,
  imports: [CommonModule, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <!-- APPLE DESIGN SYSTEM: JOURNAL ARTICLE (DESIGN.md) -->
    <div class="min-h-screen bg-white font-sans text-[#1d1d1f]">

      <ng-container *ngIf="article() as a; else notFound">
        <!-- Article header -->
        <section class="bg-[#f5f5f7] border-b border-[#e0e0e0] py-12 md:py-16 px-6">
          <div class="max-w-[720px] mx-auto">
            <a routerLink="/journal" class="text-xs font-medium text-[#D4AF37] hover:underline inline-block mb-6">&larr; The Caratloop Journal</a>
            <p class="text-xs uppercase tracking-[0.2em] font-semibold text-[#D4AF37] mb-3">{{ a.topic }}</p>
            <h1 class="font-display font-semibold text-3xl sm:text-4xl md:text-5xl text-[#1d1d1f] tracking-tight leading-tight mb-4">
              {{ a.title }}
            </h1>
            <p class="text-base sm:text-lg text-[#6e6e73] leading-relaxed">{{ a.summary }}</p>
            <p class="text-xs text-[#7a7a7a] mt-5">{{ a.readingMinutes }} min read</p>
          </div>
        </section>

        <!-- Body -->
        <article class="max-w-[720px] mx-auto px-6 py-10 md:py-14">
          <section *ngFor="let section of a.sections" class="mb-10">
            <h2 class="font-display font-semibold text-xl sm:text-2xl text-[#1d1d1f] tracking-tight mb-4">{{ section.heading }}</h2>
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
        <section class="bg-[#fafafc] border-t border-[#e0e0e0] py-12 px-4 sm:px-6 md:px-12" aria-label="More guides">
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
                  <p class="text-xs uppercase tracking-[0.15em] font-semibold text-[#D4AF37] mb-2">{{ other.topic }}</p>
                  <h3 class="font-sans font-semibold text-base text-[#1d1d1f] leading-snug group-hover:text-[#D4AF37] transition-colors">{{ other.title }}</h3>
                </div>
                <span class="text-xs text-[#7a7a7a] mt-4">{{ other.readingMinutes }} min read</span>
              </a>
            </div>
          </div>
        </section>
      </ng-container>

      <!-- Unknown slug -->
      <ng-template #notFound>
        <section class="max-w-[640px] mx-auto px-6 py-24 text-center">
          <span class="text-xs uppercase tracking-[0.2em] font-semibold text-[#D4AF37] mb-3 block">The Caratloop Journal</span>
          <h1 class="font-display font-semibold text-3xl sm:text-4xl text-[#1d1d1f] tracking-tight mb-4">We could not find that guide.</h1>
          <p class="text-sm text-[#6e6e73] leading-relaxed mb-8">
            The link may be out of date. All of our buying guides are listed in the Journal.
          </p>
          <div class="flex flex-col sm:flex-row items-center justify-center gap-3">
            <a routerLink="/journal" class="btn-apple-pill w-full sm:w-auto">Back to the Journal</a>
            <a routerLink="/products" class="btn-outline w-full sm:w-auto">Browse gemstones</a>
          </div>
        </section>
      </ng-template>
    </div>
  `,
})
export class JournalArticleComponent {
  private route = inject(ActivatedRoute);
  private seo = inject(SeoService);
  /** Present only while the server renders the page; lets an unknown slug answer 404. */
  private responseInit = inject(RESPONSE_INIT, { optional: true });

  article = signal<JournalArticle | null>(null);

  /** The next few guides after this one, wrapping round, so every article links onward. */
  more = computed(() => {
    const current = this.article();
    if (!current) return [];
    const index = JOURNAL_ARTICLES.findIndex((a) => a.slug === current.slug);
    const others: JournalArticle[] = [];
    for (let step = 1; step < JOURNAL_ARTICLES.length && others.length < MORE_GUIDES; step++) {
      others.push(JOURNAL_ARTICLES[(index + step) % JOURNAL_ARTICLES.length]);
    }
    return others;
  });

  constructor() {
    // The component is reused when one article links to another, so follow the
    // slug instead of reading it once.
    this.route.paramMap.pipe(takeUntilDestroyed()).subscribe((params) => {
      const found = findJournalArticle(params.get('slug'));
      this.article.set(found);
      if (found) {
        this.describe(found);
      } else {
        this.describeMissing();
      }
    });
  }

  private describe(article: JournalArticle): void {
    const origin = this.seo.siteOrigin();
    const url = `${origin}/journal/${article.slug}`;
    this.seo.updateTags({
      title: `${article.title} | Caratloop Journal`,
      description: article.summary,
      url,
      type: 'article',
    });
    const organization = { '@type': 'Organization', name: 'Caratloop', url: origin };
    // No datePublished or dateModified: the guides carry no dates and none is invented here.
    this.seo.setJsonLd({
      '@context': 'https://schema.org',
      '@type': 'Article',
      headline: article.title,
      description: article.summary,
      articleSection: article.topic,
      wordCount: journalWordCount(article),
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

  private describeMissing(): void {
    this.seo.updateTags({
      title: 'Guide not found | Caratloop Journal',
      description: 'This guide is not available. See all gemstone buying guides in the Caratloop Journal.',
      url: `${this.seo.siteOrigin()}/journal`,
    });
    if (this.responseInit) {
      this.responseInit.status = 404;
    }
  }
}
