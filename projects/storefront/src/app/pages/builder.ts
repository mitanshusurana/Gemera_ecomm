import { Component, DestroyRef, OnInit, PLATFORM_ID, computed, effect, inject, signal, untracked } from '@angular/core';
import { CommonModule, NgOptimizedImage, isPlatformBrowser } from '@angular/common';
import { RouterLink } from '@angular/router';
import { FormsModule } from '@angular/forms';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { forkJoin, of } from 'rxjs';
import { catchError, map, switchMap } from 'rxjs/operators';
import { BuilderService, BuilderStep, JewelryCategoryType, MetalOption, UNDECIDED } from '../services/builder.service';
import { ProductService } from '../services/product.service';
import { CategoryLabelService } from '../services/category-label.service';
import { InquiryService } from '../services/inquiry.service';
import { WhatsappEnquiryService } from '../services/whatsapp-enquiry.service';
import { CurrencyService } from '../services/currency.service';
import { AuthService } from '../services/auth.service';
import { SeoService } from '../services/seo.service';
import { PaginatedResponse, Product } from '../core/models';
import { fmtQty, soldOut } from '../core/product-display';
import { CurrencyConvertPipe } from '../pipes/currency-convert.pipe';

/** Catalogue page size and the most pages read when looking for loose stones. */
const PAGE_SIZE = 100;
const MAX_PAGES = 10;

/** Item type the API resolves for a category that holds single loose stones. */
const LOOSE_GEMSTONE = 'LOOSE_GEMSTONE';

/**
 * Longest quote request the builder composes. The column behind it
 * (`custom_inquiries.concept`) is free text; this only keeps the message to a
 * size staff can read at a glance.
 */
const MAX_CONCEPT_LENGTH = 1000;

/** GET /products/categories as it is really sent: nested to any depth, each node with its effective item type. */
interface CategoryNode {
  name?: string | null;
  displayName?: string | null;
  itemType?: string | null;
  subcategories?: CategoryNode[] | null;
}

interface CategoryInfo {
  key: string;
  itemType: string;
  label: string;
}

interface CategoryIndex {
  byName: Map<string, CategoryInfo>;
  byLabel: Map<string, CategoryInfo>;
}

interface StoneFact {
  label: string;
  value: string;
}

/** A loose stone from stock, with what the cards print about it. */
interface StoneCard {
  product: Product;
  familyId: string;
  family: string;
  image: string;
  facts: StoneFact[];
}

interface GemFamily {
  id: string;
  name: string;
  count: number;
}

interface SentRequest {
  stoneName: string;
  summary: string;
  whatsappLink: string;
}

@Component({
  selector: 'app-builder',
  standalone: true,
  imports: [CommonModule, FormsModule, RouterLink, NgOptimizedImage, CurrencyConvertPipe],
  template: `
    <!-- APPLE DESIGN SYSTEM: MADE-TO-ORDER JEWELLERY BUILDER (DESIGN.md) -->
    <div class="min-h-screen bg-white font-sans text-[#1d1d1f] pb-28">

      <!-- Sticky Frosted Stepper Header -->
      <div class="sub-nav-frosted sticky top-[96px] z-30 py-3 sm:py-4 px-4 md:px-12 border-b border-[#e0e0e0]">
        <div class="max-w-[1440px] mx-auto flex flex-col sm:flex-row items-center justify-between gap-3 sm:gap-4">
          <div class="text-center sm:text-left">
            <span class="text-xs uppercase tracking-[0.2em] font-semibold text-[#D4AF37]">Made to order</span>
            <h1 class="font-display font-semibold text-xl md:text-2xl text-[#1d1d1f]">Bespoke Jewelry Studio</h1>
          </div>

          <!-- 4-step pill progress indicator -->
          <nav *ngIf="!sent()" class="flex items-center gap-2 sm:gap-3 text-xs overflow-x-auto hide-scrollbar max-w-full py-1" aria-label="Design steps">
            <button
              *ngFor="let step of steps"
              type="button"
              (click)="builder.goToStep(step.id)"
              [disabled]="!builder.canGoToStep(step.id)"
              [attr.aria-current]="builder.currentStep() === step.id ? 'step' : null"
              [class.bg-[#1d1d1f]]="builder.currentStep() === step.id"
              [class.text-white]="builder.currentStep() === step.id"
              [class.border-[#1d1d1f]]="builder.currentStep() === step.id"
              class="px-3.5 py-2 rounded-full border border-[#e0e0e0] font-medium transition-all active-press disabled:opacity-40 whitespace-nowrap"
            >
              {{ step.id }}.<span class="sm:inline" [class.hidden]="builder.currentStep() !== step.id">&nbsp;{{ step.label }}</span>
            </button>
          </nav>

          <!-- The only priced item: the stone -->
          <div class="text-right hidden md:block min-w-[150px]">
            <ng-container *ngIf="!sent() && builder.selectedStone() as stone">
              <span class="text-[11px] text-[#7a7a7a] uppercase tracking-wider block">Your stone</span>
              <span class="font-sans font-semibold text-lg text-[#1d1d1f]">
                {{ hasPrice(stone) ? (stone.price | currencyConvert) : 'Price on request' }}
              </span>
            </ng-container>
          </div>
        </div>
      </div>

      <div class="max-w-[1440px] mx-auto px-4 md:px-12 py-8 md:py-12">

        <!-- QUOTE REQUEST SENT -->
        <div *ngIf="sent() as done" class="animate-fadeIn max-w-[640px] mx-auto text-center py-8" role="status">
          <span class="text-xs uppercase tracking-[0.2em] font-semibold text-[#D4AF37] block mb-2">Request sent</span>
          <h2 class="font-display font-semibold text-3xl md:text-4xl text-[#1d1d1f] tracking-tight">The workshop has your design.</h2>
          <p class="text-sm text-[#6e6e73] leading-relaxed mt-4">
            {{ done.summary }}, with {{ done.stoneName }}.
          </p>
          <p class="text-sm text-[#6e6e73] leading-relaxed mt-3">
            We will reply on the contact details you gave with a quote for the setting, metal and making. Nothing has been charged.
          </p>
          <div class="flex flex-col sm:flex-row items-center justify-center gap-3 mt-8">
            <button type="button" (click)="startAgain()" class="btn-apple-pill w-full sm:w-auto">Start another design</button>
            <a routerLink="/products" class="btn-outline w-full sm:w-auto">Browse gemstones</a>
            <a [href]="done.whatsappLink" target="_blank" rel="noopener" class="btn-apple-pill-secondary w-full sm:w-auto">Ask on WhatsApp</a>
          </div>
        </div>

        <ng-container *ngIf="!sent()">

          <!-- STEP 1: JEWELLERY TYPE -->
          <div *ngIf="builder.currentStep() === 1" class="animate-fadeIn">
            <div class="max-w-[800px] mx-auto text-center mb-10">
              <span class="text-xs uppercase tracking-[0.2em] font-semibold text-[#D4AF37] block mb-2">Step 1 of 4</span>
              <h2 class="font-display font-semibold text-3xl md:text-5xl text-[#1d1d1f] tracking-tight">
                What shall we make for you?
              </h2>
              <p class="text-sm text-[#7a7a7a] mt-3 leading-relaxed">
                Choose a stone from our stock and tell us how you would like it set. The workshop quotes the setting, metal and making before anything is made.
              </p>
            </div>

            <div *ngIf="noStones()" class="max-w-3xl mx-auto mb-8">
              <ng-container *ngTemplateOutlet="emptyStones"></ng-container>
            </div>

            <div class="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-4 sm:gap-6 max-w-5xl mx-auto">
              <button
                *ngFor="let cat of builder.categoryOptions"
                type="button"
                (click)="selectCategory(cat.id)"
                [attr.aria-pressed]="builder.selectedCategory() === cat.id"
                class="store-utility-card active-press cursor-pointer group text-left w-full !p-6 sm:!p-8"
                [class.!border-[#D4AF37]]="builder.selectedCategory() === cat.id"
                [class.!border-2]="builder.selectedCategory() === cat.id"
              >
                <div>
                  <div class="w-14 h-14 rounded-[12px] bg-[#f5f5f7] flex items-center justify-center text-3xl mb-5" aria-hidden="true">
                    {{ cat.icon }}
                  </div>
                  <h3 class="font-display font-semibold text-xl text-[#1d1d1f] group-hover:text-[#D4AF37] transition-colors mb-2">
                    {{ cat.name }}
                  </h3>
                  <p class="text-xs text-[#7a7a7a] leading-relaxed mb-6">
                    {{ cat.subtitle }}
                  </p>
                </div>

                <div class="flex justify-between items-center pt-4 border-t border-[#f0f0f0] w-full">
                  <span class="text-xs font-semibold text-[#D4AF37]">Made to order</span>
                  <span class="btn-apple-pill text-xs !py-1.5 !px-4">
                    {{ builder.selectedCategory() === cat.id ? '✓ Selected' : 'Choose' }} &rarr;
                  </span>
                </div>
              </button>
            </div>
          </div>

          <!-- STEP 2: STONE FROM STOCK -->
          <div *ngIf="builder.currentStep() === 2" class="animate-fadeIn">
            <div class="max-w-[800px] mx-auto text-center mb-10">
              <button type="button" (click)="builder.goToStep(1)" class="text-xs text-[#D4AF37] font-medium hover:underline mb-2 inline-block">&larr; Change jewellery type</button>
              <h2 class="font-display font-semibold text-3xl md:text-4xl text-[#1d1d1f]">Choose your stone.</h2>
              <p class="text-sm text-[#7a7a7a] mt-2 leading-relaxed">
                Loose stones from our stock. The price shown is for the stone alone. We can arrange any lab certification you need.
              </p>

              <!-- Gem family chips, built from the stones that loaded -->
              <div *ngIf="families().length > 1" class="flex flex-wrap justify-center gap-2 mt-6">
                <button
                  type="button"
                  (click)="selectedFamily.set('all')"
                  [attr.aria-pressed]="activeFamily() === 'all'"
                  [class.bg-[#1d1d1f]]="activeFamily() === 'all'"
                  [class.text-white]="activeFamily() === 'all'"
                  [class.bg-white]="activeFamily() !== 'all'"
                  class="px-4 py-2 rounded-full border border-[#e0e0e0] text-xs font-medium transition-all active-press"
                >
                  All stones ({{ stones().length }})
                </button>
                <button
                  *ngFor="let fam of families()"
                  type="button"
                  (click)="selectedFamily.set(fam.id)"
                  [attr.aria-pressed]="activeFamily() === fam.id"
                  [class.bg-[#1d1d1f]]="activeFamily() === fam.id"
                  [class.text-white]="activeFamily() === fam.id"
                  [class.bg-white]="activeFamily() !== fam.id"
                  class="px-4 py-2 rounded-full border border-[#e0e0e0] text-xs font-medium transition-all active-press"
                >
                  {{ fam.name }} ({{ fam.count }})
                </button>
              </div>
            </div>

            <div *ngIf="isLoading()" class="text-center py-16 text-sm text-[#7a7a7a]" role="status">
              Loading stones...
            </div>

            <div *ngIf="noStones()" class="max-w-3xl mx-auto">
              <ng-container *ngTemplateOutlet="emptyStones"></ng-container>
            </div>

            <div *ngIf="!isLoading()" class="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-4 sm:gap-6">
              <button
                *ngFor="let card of filteredStones(); trackBy: trackCard"
                type="button"
                (click)="selectStone(card.product)"
                [attr.aria-pressed]="builder.selectedStone()?.id === card.product.id"
                class="store-utility-card active-press cursor-pointer group text-left w-full"
                [class.!border-[#D4AF37]]="builder.selectedStone()?.id === card.product.id"
                [class.!border-2]="builder.selectedStone()?.id === card.product.id"
              >
                <div class="w-full aspect-square bg-[#f5f5f7] rounded-[12px] overflow-hidden relative mb-5">
                  <img *ngIf="card.image" [ngSrc]="card.image" fill sizes="(max-width: 640px) 100vw, (max-width: 1024px) 50vw, 33vw" class="object-contain p-4" [alt]="card.product.name">
                  <div *ngIf="!card.image" class="absolute inset-0 flex items-center justify-center text-[#D4AF37]" aria-hidden="true">
                    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.5" class="w-20 h-20"><path stroke-linecap="round" stroke-linejoin="round" d="M6 3h12l4 6-10 12L2 9l4-6zM2 9h20M12 21L7.5 9 12 3l4.5 6L12 21z" /></svg>
                  </div>
                </div>
                <div class="w-full">
                  <span class="text-xs text-[#D4AF37] uppercase tracking-wider font-semibold block mb-1">{{ card.family }}</span>
                  <h3 class="font-sans font-semibold text-lg text-[#1d1d1f] group-hover:text-[#D4AF37] transition-colors mb-3">{{ card.product.name }}</h3>

                  <div *ngIf="card.facts.length" class="flex flex-wrap gap-x-5 gap-y-2 text-[11px] text-[#7a7a7a] mb-4 bg-[#f5f5f7] p-2.5 rounded-[12px] border border-[#e0e0e0]">
                    <div *ngFor="let fact of card.facts">
                      <span class="block text-[9px] uppercase tracking-wider text-[#7a7a7a]">{{ fact.label }}</span>
                      <span class="font-semibold text-[#1d1d1f]">{{ fact.value }}</span>
                    </div>
                  </div>

                  <div class="flex justify-between items-center gap-3 pt-4 border-t border-[#f0f0f0]">
                    <span class="font-sans font-semibold text-base text-[#1d1d1f]">
                      {{ hasPrice(card.product) ? (card.product.price | currencyConvert) : 'Price on request' }}
                    </span>
                    <span class="btn-apple-pill text-xs !py-1.5 !px-4 whitespace-nowrap">
                      {{ builder.selectedStone()?.id === card.product.id ? '✓ Selected' : 'Select stone' }}
                    </span>
                  </div>
                </div>
              </button>
            </div>
          </div>

          <!-- STEP 3: DESIGN CHOICES -->
          <div *ngIf="builder.currentStep() === 3 && builder.categoryOption() as option" class="animate-fadeIn">
            <div class="max-w-[800px] mx-auto text-center mb-10">
              <button type="button" (click)="builder.goToStep(2)" class="text-xs text-[#D4AF37] font-medium hover:underline mb-2 inline-block">&larr; Change stone</button>
              <h2 class="font-display font-semibold text-3xl md:text-4xl text-[#1d1d1f]">Choose the design.</h2>
              <p class="text-sm text-[#7a7a7a] mt-2 leading-relaxed">
                These choices go to the workshop with your stone. None of them has a fixed price: the workshop quotes the piece as a whole.
              </p>
            </div>

            <div class="max-w-3xl mx-auto space-y-8">

              <!-- Setting style -->
              <section aria-labelledby="bd-style">
                <h3 id="bd-style" class="text-xs font-semibold text-[#1d1d1f] uppercase tracking-wider mb-3">Setting style</h3>
                <div class="grid grid-cols-1 sm:grid-cols-2 gap-3">
                  <button
                    *ngFor="let style of option.styles"
                    type="button"
                    (click)="builder.selectedStyle.set(style.name)"
                    [attr.aria-pressed]="builder.selectedStyle() === style.name"
                    class="text-left w-full bg-white border border-[#e0e0e0] rounded-[12px] px-4 py-3 transition-colors active-press hover:border-[#D4AF37]/40"
                    [class.!border-[#D4AF37]]="builder.selectedStyle() === style.name"
                    [class.!border-2]="builder.selectedStyle() === style.name"
                  >
                    <span class="block text-sm font-semibold text-[#1d1d1f]">{{ style.name }}</span>
                    <span class="block text-xs text-[#7a7a7a] mt-0.5 leading-relaxed">{{ style.note }}</span>
                  </button>
                </div>
              </section>

              <!-- Metal -->
              <section aria-labelledby="bd-metal">
                <h3 id="bd-metal" class="text-xs font-semibold text-[#1d1d1f] uppercase tracking-wider mb-3">Metal</h3>
                <div class="flex flex-wrap gap-2">
                  <button
                    *ngFor="let metal of builder.metalOptions"
                    type="button"
                    (click)="selectMetalOption(metal)"
                    [attr.aria-pressed]="builder.selectedMetal() === metal.id"
                    [class.bg-[#1d1d1f]]="builder.selectedMetal() === metal.id"
                    [class.text-white]="builder.selectedMetal() === metal.id"
                    [class.bg-white]="builder.selectedMetal() !== metal.id"
                    class="px-4 py-2 rounded-full border border-[#e0e0e0] text-xs font-medium transition-all active-press flex items-center gap-2"
                  >
                    <span class="w-3 h-3 rounded-full border border-[#e0e0e0]" [style.background-color]="metal.colorCode"></span>
                    <span>{{ metal.name }}</span>
                  </button>
                </div>
              </section>

              <!-- Size -->
              <section>
                <label for="bd-size" class="block text-xs font-semibold text-[#1d1d1f] uppercase tracking-wider mb-3">{{ option.sizingLabel }}</label>
                <select
                  id="bd-size"
                  class="input-field"
                  [ngModel]="builder.selectedSizeOrLength()"
                  (ngModelChange)="builder.selectedSizeOrLength.set($event)"
                >
                  <option *ngFor="let size of option.sizingOptions" [value]="size">{{ size }}</option>
                </select>
              </section>

              <!-- Engraving -->
              <section>
                <label for="bd-engraving" class="block text-xs font-semibold text-[#1d1d1f] uppercase tracking-wider mb-3">Engraving (optional)</label>
                <input
                  id="bd-engraving"
                  type="text"
                  class="input-field"
                  [ngModel]="builder.customEngraving()"
                  (ngModelChange)="builder.customEngraving.set($event)"
                  maxlength="20"
                  placeholder="Up to 20 characters"
                >
              </section>

              <div class="pt-2">
                <button type="button" (click)="builder.goToStep(4)" [disabled]="!builder.canGoToStep(4)" class="btn-apple-pill w-full sm:w-auto">
                  Review your design &rarr;
                </button>
                <p *ngIf="!builder.selectedStyle()" class="text-xs text-[#7a7a7a] mt-3">Choose a setting style to continue.</p>
              </div>
            </div>
          </div>

          <!-- STEP 4: REVIEW AND REQUEST A QUOTE -->
          <div *ngIf="builder.currentStep() === 4 && builder.selectedStone() as stone" class="animate-fadeIn">
            <div class="max-w-[800px] mx-auto text-center mb-10">
              <span class="text-xs uppercase tracking-[0.2em] font-semibold text-[#D4AF37] block mb-2">Step 4 of 4</span>
              <h2 class="font-display font-semibold text-3xl md:text-4xl text-[#1d1d1f]">Review and request a quote.</h2>
              <p class="text-sm text-[#7a7a7a] mt-2 leading-relaxed">Check the design, then send it to the workshop. Nothing is charged now.</p>
            </div>

            <div class="max-w-5xl mx-auto grid grid-cols-1 lg:grid-cols-12 gap-6 lg:gap-10 items-start">

              <!-- Left: the stone -->
              <div class="lg:col-span-6 bg-[#f5f5f7] rounded-[18px] border border-[#e0e0e0] p-6 sm:p-10 flex flex-col items-center text-center">
                <div class="w-48 h-48 sm:w-64 sm:h-64 relative mb-6">
                  <img *ngIf="imageOf(stone) as src" [ngSrc]="src" fill sizes="256px" class="object-contain" [alt]="stone.name">
                  <div *ngIf="!imageOf(stone)" class="absolute inset-0 flex items-center justify-center text-[#D4AF37]" aria-hidden="true">
                    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.5" class="w-28 h-28"><path stroke-linecap="round" stroke-linejoin="round" d="M6 3h12l4 6-10 12L2 9l4-6zM2 9h20M12 21L7.5 9 12 3l4.5 6L12 21z" /></svg>
                  </div>
                </div>
                <span class="text-xs uppercase tracking-[0.2em] font-semibold text-[#D4AF37] block mb-1">Your stone</span>
                <h3 class="font-display font-semibold text-2xl text-[#1d1d1f] mb-1">{{ stone.name }}</h3>
                <p *ngIf="stone.sku" class="text-xs text-[#7a7a7a] font-mono">SKU {{ stone.sku }}</p>
                <a [routerLink]="['/products', stone.id]" class="text-xs text-[#D4AF37] font-medium hover:underline mt-3">View the stone's full details</a>
              </div>

              <!-- Right: the design, the price that is known, and the request -->
              <div class="lg:col-span-6 bg-white border border-[#e0e0e0] rounded-[18px] p-6 sm:p-8 space-y-6">
                <div>
                  <h3 class="font-semibold text-base text-[#1d1d1f] border-b border-[#e0e0e0] pb-3">Your design</h3>
                  <dl class="text-sm divide-y divide-[#f0f0f0]">
                    <div *ngFor="let row of designRows()" class="flex justify-between gap-4 py-2.5">
                      <dt class="text-[#7a7a7a]">{{ row.label }}</dt>
                      <dd class="font-medium text-[#1d1d1f] text-right break-words min-w-0">{{ row.value }}</dd>
                    </div>
                  </dl>
                  <div class="flex flex-wrap gap-x-4 gap-y-1 mt-2">
                    <button type="button" (click)="builder.goToStep(3)" class="text-[11px] text-[#D4AF37] hover:underline">Change design</button>
                    <button type="button" (click)="builder.goToStep(2)" class="text-[11px] text-[#D4AF37] hover:underline">Change stone</button>
                  </div>
                </div>

                <!-- What is priced and what is quoted -->
                <div class="space-y-3 pt-4 border-t border-[#e0e0e0] text-sm">
                  <div class="flex justify-between items-start gap-4">
                    <span class="text-[#1d1d1f] min-w-0 break-words">{{ stone.name }}</span>
                    <span class="font-semibold text-[#1d1d1f] whitespace-nowrap">
                      {{ hasPrice(stone) ? (stone.price | currencyConvert) : 'Price on request' }}
                    </span>
                  </div>
                  <div class="flex justify-between items-start gap-4">
                    <span class="text-[#1d1d1f]">Setting, metal and making</span>
                    <span class="font-semibold text-[#1d1d1f] text-right">Quoted by the workshop</span>
                  </div>
                  <p class="text-[11px] text-[#7a7a7a] leading-relaxed">
                    The price above is for the stone only. The workshop works out the setting, metal and making for this design and sends you a quote before anything is made.
                  </p>
                </div>

                <!-- Quote request -->
                <form (ngSubmit)="submitQuote()" class="space-y-4 pt-4 border-t border-[#e0e0e0]" novalidate>
                  <h3 class="font-semibold text-base text-[#1d1d1f]">Where should we send the quote?</h3>
                  <div>
                    <label for="bq-name" class="block text-xs font-semibold text-[#1d1d1f] uppercase tracking-wider mb-2">Your name *</label>
                    <input id="bq-name" name="name" type="text" class="input-field" autocomplete="name" maxlength="100" required
                           [ngModel]="contactName()" (ngModelChange)="contactName.set($event)">
                  </div>
                  <div class="grid grid-cols-1 sm:grid-cols-2 gap-4">
                    <div>
                      <label for="bq-phone" class="block text-xs font-semibold text-[#1d1d1f] uppercase tracking-wider mb-2">Phone</label>
                      <input id="bq-phone" name="phone" type="tel" class="input-field" autocomplete="tel" maxlength="20"
                             [ngModel]="contactPhone()" (ngModelChange)="contactPhone.set($event)">
                    </div>
                    <div>
                      <label for="bq-email" class="block text-xs font-semibold text-[#1d1d1f] uppercase tracking-wider mb-2">E-mail</label>
                      <input id="bq-email" name="email" type="email" class="input-field" autocomplete="email" maxlength="120"
                             [ngModel]="contactEmail()" (ngModelChange)="contactEmail.set($event)">
                    </div>
                  </div>
                  <p class="text-[11px] text-[#7a7a7a]">Give a phone number or an e-mail address, whichever you prefer us to use.</p>

                  <p *ngIf="formError()" class="text-xs text-red-600" role="alert">{{ formError() }}</p>

                  <button type="submit" [disabled]="submitting()" class="btn-apple-pill w-full !py-3.5 text-sm">
                    {{ submitting() ? 'Sending your request...' : 'Request a quote for this design' }}
                  </button>
                  <a [href]="whatsappLink()" target="_blank" rel="noopener" class="btn-apple-pill-secondary w-full !py-3.5 text-sm">
                    Ask on WhatsApp
                  </a>
                </form>
              </div>

            </div>
          </div>

        </ng-container>
      </div>

      <!-- Floating bar: the stone chosen so far and the next step -->
      <div *ngIf="!sent() && builder.currentStep() < 4 && builder.selectedStone() as stone" class="fixed bottom-0 left-0 w-full bg-[#f5f5f7]/95 backdrop-blur-xl border-t border-[#e0e0e0] py-3 px-4 md:px-12 z-40">
        <div class="max-w-[1440px] mx-auto flex items-center justify-between gap-3">
          <div class="min-w-0 flex-1">
            <span class="text-xs text-[#7a7a7a] block">Your stone</span>
            <span class="font-sans font-semibold text-sm sm:text-base text-[#1d1d1f] truncate block">{{ stone.name }}</span>
          </div>

          <div class="flex items-center gap-3 flex-shrink-0">
            <span class="hidden sm:inline font-sans font-semibold text-base text-[#1d1d1f]">
              {{ hasPrice(stone) ? (stone.price | currencyConvert) : 'Price on request' }}
            </span>
            <button type="button" (click)="nextStep()" [disabled]="!canAdvance()" class="btn-apple-pill text-xs !py-2 !px-4 whitespace-nowrap">
              Next step &rarr;
            </button>
          </div>
        </div>
      </div>

      <!-- No loose stones to choose from: the custom design form takes it from here -->
      <ng-template #emptyStones>
        <div class="bg-[#f5f5f7] border border-[#e0e0e0] rounded-[18px] p-6 sm:p-8 text-center">
          <h3 class="font-display font-semibold text-xl text-[#1d1d1f]">
            {{ loadFailed() ? 'We could not load our stones just now.' : 'No loose stones are listed online right now.' }}
          </h3>
          <p class="text-sm text-[#6e6e73] leading-relaxed mt-2 mb-5">
            You can still describe the stone and the piece you have in mind and send it to the workshop.
          </p>
          <div class="flex flex-col sm:flex-row items-center justify-center gap-3">
            <a routerLink="/custom-design" class="btn-apple-pill w-full sm:w-auto">Describe your design</a>
            <button *ngIf="loadFailed()" type="button" (click)="loadStones()" class="btn-outline w-full sm:w-auto">Try again</button>
          </div>
        </div>
      </ng-template>

    </div>
  `
})
export class BuilderComponent implements OnInit {
  builder = inject(BuilderService);
  private productService = inject(ProductService);
  private categoryLabels = inject(CategoryLabelService);
  private inquiryService = inject(InquiryService);
  private whatsapp = inject(WhatsappEnquiryService);
  private currency = inject(CurrencyService);
  private auth = inject(AuthService);
  private seo = inject(SeoService);
  private destroyRef = inject(DestroyRef);
  private platformId = inject(PLATFORM_ID);

  readonly steps: { id: BuilderStep; label: string }[] = [
    { id: 1, label: 'Type' },
    { id: 2, label: 'Stone' },
    { id: 3, label: 'Design' },
    { id: 4, label: 'Review' },
  ];

  /** Loose stones in stock, newest first. */
  stones = signal<StoneCard[]>([]);
  isLoading = signal(true);
  loadFailed = signal(false);
  noStones = computed(() => !this.isLoading() && this.stones().length === 0);

  selectedFamily = signal<string>('all');

  /** One chip per gem category that actually has a stone in the list. */
  families = computed<GemFamily[]>(() => {
    const byId = new Map<string, GemFamily>();
    for (const card of this.stones()) {
      const family = byId.get(card.familyId);
      if (family) {
        family.count++;
      } else {
        byId.set(card.familyId, { id: card.familyId, name: card.family, count: 1 });
      }
    }
    return [...byId.values()].sort((a, b) => a.name.localeCompare(b.name));
  });

  /** The chosen chip, or 'all' when that family has no stones any more. */
  activeFamily = computed(() => {
    const chosen = this.selectedFamily();
    return this.families().some((f) => f.id === chosen) ? chosen : 'all';
  });

  filteredStones = computed(() => {
    const family = this.activeFamily();
    const all = this.stones();
    return family === 'all' ? all : all.filter((card) => card.familyId === family);
  });

  // Quote request
  contactName = signal('');
  contactPhone = signal('');
  contactEmail = signal('');
  submitting = signal(false);
  formError = signal('');
  sent = signal<SentRequest | null>(null);

  /** "Ring / Halo / 18K Yellow Gold / Size 7 (US)", plus the engraving when there is one. */
  designSummary = computed(() => {
    const style = this.builder.selectedStyle();
    const size = this.builder.selectedSizeOrLength();
    const parts = [
      this.builder.categoryOption()?.name ?? 'Jewellery',
      !style || style === UNDECIDED ? 'style to advise' : style,
      this.builder.selectedMetalName(),
      size === UNDECIDED ? 'size to advise' : size,
    ];
    const engraving = this.builder.customEngraving().trim();
    if (engraving) parts.push(`engraving "${engraving}"`);
    return parts.join(' / ');
  });

  designRows = computed(() => {
    const option = this.builder.categoryOption();
    const rows = [
      { label: 'Jewellery type', value: option?.name ?? '' },
      { label: 'Setting style', value: this.builder.selectedStyle() ?? '' },
      { label: 'Metal', value: this.builder.selectedMetalName() },
      { label: option?.sizingLabel ?? 'Size', value: this.builder.selectedSizeOrLength() },
    ];
    const engraving = this.builder.customEngraving().trim();
    if (engraving) rows.push({ label: 'Engraving', value: engraving });
    return rows;
  });

  whatsappLink = computed(() => {
    const stone = this.builder.selectedStone();
    if (!stone) return this.whatsapp.link();
    return this.whatsapp.link({
      kind: 'product',
      title: stone.name,
      sku: stone.sku,
      price: this.hasPrice(stone) ? this.currency.format(stone.price) : undefined,
      url: this.stoneUrl(stone),
      notes: [`I would like it made to order: ${this.designSummary()}`],
    });
  });

  constructor() {
    // A signed-in customer's details arrive after the page; fill only what is still empty.
    effect(() => {
      const user = this.auth.currentUser();
      if (!user) return;
      untracked(() => {
        if (!this.contactName()) {
          this.contactName.set([user.firstName, user.lastName].filter(Boolean).join(' ').trim());
        }
        if (!this.contactEmail() && user.email) this.contactEmail.set(user.email);
        if (!this.contactPhone() && user.phone) this.contactPhone.set(user.phone);
      });
    });

    // Each step is a new screen: start it at the top (the stone list can be long on a phone).
    let firstRun = true;
    effect(() => {
      this.builder.currentStep();
      this.sent();
      if (firstRun) {
        firstRun = false;
        return;
      }
      if (isPlatformBrowser(this.platformId) && typeof window !== 'undefined') {
        window.scrollTo({ top: 0 });
      }
    });
  }

  ngOnInit() {
    this.seo.updateTags({
      title: 'Design Your Jewellery | Caratloop',
      description:
        'Choose a loose gemstone from our stock, pick the setting style, metal and size, and ask the workshop for a quote to make it to order.',
      url: `${this.seo.siteOrigin()}/builder`,
    });
    this.loadStones();
  }

  /**
   * The API has no item-type filter and `category` matches one slug exactly
   * (a parent slug does not match its children), so the published catalogue is
   * read page by page and filtered here: a product is a loose stone when its
   * `category` (or failing that its `subCategory`) is a category whose item
   * type in GET /products/categories is LOOSE_GEMSTONE. Sold-out stones are
   * left out.
   */
  loadStones(): void {
    this.isLoading.set(true);
    this.loadFailed.set(false);
    const page = (index: number) => this.productService.getProducts(index, PAGE_SIZE, { sort: 'newest' });

    forkJoin({
      tree: this.productService.getCategories().pipe(catchError(() => of(null))),
      first: page(0),
    })
      .pipe(
        switchMap(({ tree, first }) => {
          const pages = Math.min(first?.totalPages ?? 1, MAX_PAGES);
          const rest = pages > 1
            ? forkJoin(Array.from({ length: pages - 1 }, (_, i) => page(i + 1)))
            : of([] as PaginatedResponse<Product>[]);
          return rest.pipe(
            map((more) => ({ tree, products: [first, ...more].flatMap((r) => r?.content ?? []) })),
          );
        }),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: ({ tree, products }) => {
          const index = this.indexCategories((tree?.categories ?? []) as CategoryNode[]);
          const cards: StoneCard[] = [];
          for (const product of products) {
            if (soldOut(product)) continue;
            const category = this.categoryOf(product, index);
            if (category?.itemType !== LOOSE_GEMSTONE) continue;
            cards.push({
              product,
              familyId: category.key,
              family: category.label || this.categoryLabels.label(product.category),
              image: this.imageOf(product),
              facts: this.factsOf(product),
            });
          }
          this.stones.set(cards);
          // Without the category tree nothing can be recognised as a loose stone.
          this.loadFailed.set(tree === null);
          this.isLoading.set(false);

          // A stone picked on an earlier visit may have sold since.
          const chosen = this.builder.selectedStone();
          if (chosen && tree !== null && !cards.some((card) => card.product.id === chosen.id)) {
            this.builder.clearStone();
          }
        },
        error: () => {
          this.stones.set([]);
          this.loadFailed.set(true);
          this.isLoading.set(false);
        },
      });
  }

  /** System name and display name of every category, at any depth, with its effective item type. */
  private indexCategories(
    nodes: CategoryNode[] | null | undefined,
    inherited = '',
    index: CategoryIndex = { byName: new Map(), byLabel: new Map() },
  ): CategoryIndex {
    for (const node of nodes ?? []) {
      const key = (node.name ?? '').trim().toLowerCase();
      const label = (node.displayName ?? '').trim();
      const itemType = (node.itemType || inherited || '').trim().toUpperCase();
      const info: CategoryInfo = { key: key || label.toLowerCase(), itemType, label };
      if (key && !index.byName.has(key)) index.byName.set(key, info);
      if (label && !index.byLabel.has(label.toLowerCase())) index.byLabel.set(label.toLowerCase(), info);
      this.indexCategories(node.subcategories, itemType, index);
    }
    return index;
  }

  /** Same order as the API's own item-type lookup: category first, then subCategory; system name before display name. */
  private categoryOf(product: Product, index: CategoryIndex): CategoryInfo | null {
    const subCategory = (product as Product & { subCategory?: string }).subCategory ?? product.subcategory;
    for (const raw of [product.category, subCategory]) {
      const key = (raw ?? '').trim().toLowerCase();
      if (!key) continue;
      const info = index.byName.get(key) ?? index.byLabel.get(key);
      if (info?.itemType) return info;
    }
    return null;
  }

  /** Only what the product really carries; nothing is filled in when a field is empty. */
  private factsOf(product: Product): StoneFact[] {
    const facts: StoneFact[] = [];
    if (Number(product.caratWeight) > 0) facts.push({ label: 'Weight', value: `${fmtQty(product.caratWeight)} ct` });
    if (product.shape?.trim()) facts.push({ label: 'Shape', value: product.shape.trim() });
    if (product.measurements?.trim()) facts.push({ label: 'Size', value: product.measurements.trim() });
    return facts;
  }

  imageOf(product: Product): string {
    return product.imageUrl || product.images?.[0] || '';
  }

  hasPrice(product: Product): boolean {
    return Number(product.price) > 0;
  }

  trackCard(_index: number, card: StoneCard): string {
    return card.product.id;
  }

  selectCategory(category: JewelryCategoryType) {
    this.builder.setCategory(category);
  }

  selectMetalOption(metal: MetalOption) {
    this.builder.selectedMetal.set(metal.id);
  }

  selectStone(product: Product) {
    this.builder.setStone(product);
  }

  canAdvance(): boolean {
    const next = this.builder.currentStep() + 1;
    return next <= 4 && this.builder.canGoToStep(next as BuilderStep);
  }

  nextStep() {
    if (this.canAdvance()) {
      this.builder.goToStep((this.builder.currentStep() + 1) as BuilderStep);
    }
  }

  private stoneUrl(stone: Product): string {
    return `${this.seo.siteOrigin()}/products/${stone.id}`;
  }

  /**
   * The message the shop reads: every selection, then the stone's name, SKU
   * and product URL. The SKU and URL identify the stone, so when the text
   * would pass the column limit it is the name that is shortened.
   */
  private conceptFor(stone: Product): string {
    const head = `Builder: ${this.designSummary()}. Stone: `;
    const tail = `${stone.sku ? `, SKU ${stone.sku}` : ''}, ${this.stoneUrl(stone)}`;
    const room = MAX_CONCEPT_LENGTH - head.length - tail.length;
    let name = (stone.name ?? '').replace(/\s+/g, ' ').trim();
    if (name.length > room) {
      name = room > 1 ? `${name.slice(0, room - 1).trimEnd()}…` : '';
    }
    return `${head}${name}${tail}`.slice(0, MAX_CONCEPT_LENGTH);
  }

  /** Sends the design to the shop as a custom-design inquiry (POST /inquiries). */
  submitQuote(): void {
    const stone = this.builder.selectedStone();
    if (!stone || this.submitting()) return;

    const name = this.contactName().trim();
    const phone = this.contactPhone().trim();
    const email = this.contactEmail().trim();
    const phoneDigits = phone.replace(/\D/g, '').length;

    if (!name) {
      this.formError.set('Please enter your name.');
      return;
    }
    if (!phone && !email) {
      this.formError.set('Please give a phone number or an e-mail address so we can send the quote.');
      return;
    }
    if (phone && (phoneDigits < 10 || phoneDigits > 15)) {
      this.formError.set('Please check the phone number.');
      return;
    }
    if (email && !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email)) {
      this.formError.set('Please check the e-mail address.');
      return;
    }

    // The endpoint reads name, email, phone and concept as form fields and
    // requires all four to be present; the one the customer left out is sent empty.
    const formData = new FormData();
    formData.append('name', name);
    formData.append('email', email);
    formData.append('phone', phone);
    formData.append('concept', this.conceptFor(stone));

    const done: SentRequest = {
      stoneName: stone.name,
      summary: this.designSummary(),
      whatsappLink: this.whatsappLink(),
    };

    this.formError.set('');
    this.submitting.set(true);
    this.inquiryService.createInquiry(formData).subscribe({
      next: () => {
        this.submitting.set(false);
        this.sent.set(done);
        this.builder.reset();
      },
      error: () => {
        this.submitting.set(false);
        this.formError.set('We could not send your request. Please try again, or ask on WhatsApp.');
      },
    });
  }

  startAgain(): void {
    this.sent.set(null);
  }
}
