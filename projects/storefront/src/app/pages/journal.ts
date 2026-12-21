import { ChangeDetectionStrategy, Component, OnInit, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { RouterLink } from '@angular/router';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { JournalService, JournalSummary } from '../services/journal.service';
import { SeoService } from '../services/seo.service';

@Component({
  selector: 'app-journal',
  standalone: true,
  imports: [CommonModule, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <!-- APPLE DESIGN SYSTEM: JOURNAL INDEX (DESIGN.md) -->
    <div class="min-h-screen bg-white font-sans text-[#1d1d1f]">
      <!-- Header -->
      <section class="bg-[#f5f5f7] border-b border-[#e0e0e0] py-16 md:py-20 px-6 text-center">
        <div class="max-w-[980px] mx-auto">
          <span class="text-xs uppercase tracking-[0.2em] font-semibold text-[#D4AF37] mb-3 block">The Caratloop Journal</span>
          <h1 class="font-display font-semibold text-4xl sm:text-5xl text-[#1d1d1f] tracking-tight mb-4">
            Gemstone buying guides
          </h1>
          <p class="text-base sm:text-lg text-[#6e6e73] max-w-2xl mx-auto leading-relaxed">
            Plain guides to weight, colour, treatments, laboratory reports and care, written for people buying gemstones in India.
          </p>
        </div>
      </section>

      <!-- Article list -->
      <section class="max-w-[1100px] mx-auto px-4 sm:px-6 md:px-12 py-12 md:py-16" aria-label="Guides">
        <p *ngIf="status() === 'loading'" class="text-sm text-[#6e6e73] text-center py-8">Loading the guides...</p>
        <p *ngIf="status() === 'failed'" class="text-sm text-[#6e6e73] text-center py-8" role="status">
          The guides could not be loaded just now. Please try again in a moment.
        </p>
        <p *ngIf="status() === 'ready' && articles().length === 0" class="text-sm text-[#6e6e73] text-center py-8">
          No guides have been published yet.
        </p>
        <div *ngIf="articles().length > 0" class="grid grid-cols-1 md:grid-cols-2 gap-5 md:gap-6">
          <a
            *ngFor="let article of articles()"
            [routerLink]="['/journal', article.slug]"
            class="store-utility-card active-press group !p-6 sm:!p-8"
          >
            <div>
              <p *ngIf="article.topic" class="text-xs uppercase tracking-[0.15em] font-semibold text-[#D4AF37] mb-3">{{ article.topic }}</p>
              <h2 class="font-display font-semibold text-xl sm:text-2xl text-[#1d1d1f] tracking-tight leading-snug mb-3 group-hover:text-[#D4AF37] transition-colors">
                {{ article.title }}
              </h2>
              <p *ngIf="article.summary" class="text-sm text-[#6e6e73] leading-relaxed">{{ article.summary }}</p>
            </div>
            <div class="flex items-center justify-between mt-6 pt-4 border-t border-[#f0f0f0] text-xs">
              <span class="text-[#7a7a7a]">{{ article.readingMinutes }} min read</span>
              <span class="font-semibold text-[#D4AF37]">Read the guide &rarr;</span>
            </div>
          </a>
        </div>
      </section>

      <!-- Call to action -->
      <section class="bg-[#fafafc] border-t border-[#e0e0e0] py-14 px-6 text-center">
        <div class="max-w-[640px] mx-auto">
          <h2 class="font-display font-semibold text-2xl sm:text-3xl text-[#1d1d1f] tracking-tight mb-3">
            Have a question about a particular stone?
          </h2>
          <p class="text-sm text-[#6e6e73] leading-relaxed mb-6">
            Ask before you buy, and ask for the answer in writing. We can arrange any lab certification you need.
          </p>
          <div class="flex flex-col sm:flex-row items-center justify-center gap-3">
            <a routerLink="/products" class="btn-apple-pill w-full sm:w-auto">Browse gemstones</a>
            <a routerLink="/contact" class="btn-outline w-full sm:w-auto">Ask us a question</a>
          </div>
        </div>
      </section>
    </div>
  `,
})
export class JournalComponent implements OnInit {
  private seo = inject(SeoService);
  private journal = inject(JournalService);

  /** The published guides, as the store API lists them (newest first). */
  readonly articles = signal<JournalSummary[]>([]);
  readonly status = signal<'loading' | 'ready' | 'failed'>('loading');

  constructor() {
    this.journal
      .listArticles()
      .pipe(takeUntilDestroyed())
      .subscribe({
        next: (articles) => {
          this.articles.set(articles);
          this.status.set('ready');
          this.describeList(articles);
        },
        error: () => {
          this.articles.set([]);
          this.status.set('failed');
        },
      });
  }

  ngOnInit(): void {
    this.seo.updateTags({
      title: 'Gemstone Buying Guides | The Caratloop Journal',
      description:
        'Guides for buying gemstones in India: weight, colour, treatments, laboratory reports and jewellery care.',
      url: `${this.seo.siteOrigin()}/journal`,
    });
  }

  /** Structured data for the list; written once the guides are known. */
  private describeList(articles: JournalSummary[]): void {
    if (articles.length === 0) return;
    const origin = this.seo.siteOrigin();
    this.seo.setJsonLd({
      '@context': 'https://schema.org',
      '@type': 'ItemList',
      name: 'The Caratloop Journal',
      itemListElement: articles.map((article, index) => ({
        '@type': 'ListItem',
        position: index + 1,
        name: article.title,
        url: `${origin}/journal/${article.slug}`,
      })),
    });
  }
}
