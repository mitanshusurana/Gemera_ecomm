import {
  Component,
  OnInit,
  OnDestroy,
  AfterViewInit,
  signal,
  computed,
  inject,
  ChangeDetectionStrategy,
  ViewEncapsulation,
  ViewChild,
  ElementRef,
  effect,
  DestroyRef,
  PLATFORM_ID,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { retry, throwError, timer } from 'rxjs';
import { CommonModule, NgOptimizedImage, isPlatformBrowser } from '@angular/common';
import { ActivatedRoute, RouterLink, Router } from '@angular/router';
import { ProductService } from '../services/product.service';
import { ReviewService, Review } from '../services/review.service';
import { AuthService } from '../services/auth.service';
import { CartService } from '../services/cart.service';
import {
  ProductDetail,
  Product,
  CustomizationOption,
  PriceBreakdown,
} from '../core/models';
import { ToastService } from '../services/toast.service';
import { FormsModule } from '@angular/forms';
import { SizeGuideModalComponent } from '../components/size-guide-modal';
import { HistoryService } from '../services/history.service';
import { SettingService } from '../services/setting.service';
import { WhatsappEnquiryService } from '../services/whatsapp-enquiry.service';
import { RING_CATEGORIES } from '../core/constants';
import { CurrencyConvertPipe } from '../pipes/currency-convert.pipe';
import { CurrencyService } from '../services/currency.service';
import {
  fmtQty,
  unitLabel,
  unitRate,
  totalSuffix,
  gemGradeLabel,
  saleModeLabel,
  plainOrStuddedLabel,
  soldOut,
  makingLine,
  isLooseStone,
  rattiLine,
  scarcityLabel,
} from '../core/product-display';
import { environment } from '../../environments/environment';
import { AppointmentService, AppointmentType } from '../services/appointment.service';
import { AppointmentSlotPickerComponent, SlotSelection } from '../components/appointment-slot-picker';
import { FormBuilder, FormGroup, Validators, ReactiveFormsModule } from '@angular/forms';
import { SeoService } from '../services/seo.service';
import { VirtualTryOnComponent } from '../components/virtual-try-on';
import { WishlistService } from '../services/wishlist.service';
import { CategoryLabelService } from '../services/category-label.service';

/**
 * Keys each item-type block of Master Specifications renders. They are hidden
 * from the "Additional Specifications" catch-all only while that block shows,
 * so nothing the API sends is ever silently dropped.
 */
// Rows the "Gemological grading" block renders; hidden from the catch-all
// while that block shows, otherwise Species, Variety, Shape... appeared twice.
const GEM_KEYS = ['gemGrade', 'species', 'variety', 'shape', 'cut', 'caratWeight', 'colorHue', 'colorTone',
  'colorSaturation', 'colorTradeTerm', 'clarity', 'measurements', 'treatmentStatus', 'labReportNumber',
  'certificateLab', 'certificateImage', 'polish', 'symmetry', 'fluorescence', 'girdle', 'culet',
  'tablePercentage', 'depthPercentage', 'originProvenance', 'mineOrigin'];
const LOT_KEYS = ['pieceCount', 'lotTotalCaratWeight', 'averagePieceWeight', 'sizeRange', 'calibrated', 'lotNumber'];
const ROUGH_KEYS = ['roughMaterial', 'roughWeight', 'pieceCount', 'lotTotalCaratWeight', 'sizeRange', 'lotNumber',
  'mineOrigin', 'matrixParentRock', 'crystalMorphology', 'manufacturingStage'];
const IDOL_KEYS = ['gemstoneMaterial', 'subjectDeityName', 'heightInches', 'carvingStyle', 'carvingTechnique',
  'asana', 'mudra', 'ayudha', 'vahana', 'artistName'];

/** Schema.org `material`: the metal when the piece has one, else the gemstone material. */
function productMaterial(p: Product): string {
  return (
    p.metalDetails?.metalType ||
    p.metal ||
    p.specifications?.metalDetails?.[0]?.type ||
    p.gemstoneMaterial ||
    p.material ||
    p.roughMaterial ||
    ''
  ).toString().trim();
}

/** PropertyValue entries for the attributes Google Shopping reads; only fields the product actually has. */
function productProperties(p: Product): { '@type': 'PropertyValue'; name: string; value: string }[] {
  const out: { '@type': 'PropertyValue'; name: string; value: string }[] = [];
  const add = (name: string, value: unknown, unit = '') => {
    if (value === undefined || value === null || value === '') return;
    if (typeof value === 'number' && !Number.isFinite(value)) return;
    out.push({ '@type': 'PropertyValue', name, value: `${value}${unit}` });
  };
  const caratWeight =
    p.caratWeight ??
    p.lotTotalCaratWeight ??
    p.stoneDetails?.find((s) => s.totalCaratWeight)?.totalCaratWeight ??
    p.specifications?.carat ??
    p.specifications?.diamondDetails?.[0]?.carat;
  add('Carat weight', caratWeight, ' ct');
  add('Metal purity', p.metalDetails?.metalPurity || p.purity || p.specifications?.metalDetails?.[0]?.purity);
  add('Gross weight', p.grossWeight ?? p.specifications?.productDetails?.grossWeight, ' g');
  add(
    'Stone type',
    p.stoneDetails?.find((s) => s.stoneType)?.stoneType ||
      p.variety ||
      p.species ||
      p.gemstones?.[0] ||
      p.specifications?.diamondDetails?.[0]?.type,
  );
  if (p.certificateLab || p.labReportNumber) {
    add('Certificate', [p.certificateLab, p.labReportNumber].filter(Boolean).join(' '));
  }
  return out;
}

/** `YYYY-MM-DD` for today plus `days` (schema.org priceValidUntil). */
function isoDateDaysFromNow(days: number): string {
  const d = new Date();
  d.setDate(d.getDate() + days);
  return d.toISOString().slice(0, 10);
}
const STRAND_KEYS = ['material', 'beadStyle', 'beadSizeMm', 'sizeRange', 'strandLengthInches', 'strandCount',
  'pieceCount', 'layoutPattern'];
const COMPONENT_KEYS = ['componentType', 'material', 'purity', 'pieceCount', 'quantityPcs', 'weightPerPiece',
  'totalWeight', 'sizeRange', 'beadSizeMm'];

@Component({
  selector: 'app-product-detail',
  standalone: true,
  imports: [
    CommonModule,
    NgOptimizedImage,
    RouterLink,
    FormsModule,
    ReactiveFormsModule,
    SizeGuideModalComponent,
    CurrencyConvertPipe,
    VirtualTryOnComponent,
    AppointmentSlotPickerComponent
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  encapsulation: ViewEncapsulation.None,
  template: `
    <!-- APPLE DESIGN SYSTEM: PRODUCT DETAIL & CONFIGURATOR (DESIGN.md) -->
    <div class="min-h-screen bg-white font-sans text-[#1d1d1f] pb-24">
      
      <!-- Sub-Nav Breadcrumb -->
      <nav class="bg-[#f5f5f7] border-b border-[#e0e0e0] py-3 px-6 md:px-12">
        <div class="max-w-[1440px] mx-auto flex items-center justify-between text-xs text-[#7a7a7a]">
          <div class="flex items-center gap-2">
            <a routerLink="/" class="hover:text-[#1d1d1f] transition-colors">Home</a>
            <span>/</span>
            <a routerLink="/products" class="hover:text-[#1d1d1f] transition-colors">Collections</a>
            <span>/</span>
            <span class="text-[#1d1d1f] font-medium truncate max-w-[240px]">{{ product()?.name }}</span>
          </div>
          <span *ngIf="product()?.specifications?.productDetails?.sku || product()?.sku as sku" class="hidden sm:inline font-mono text-[11px] text-[#7a7a7a]">
            SKU: {{ sku }}
          </span>
        </div>
      </nav>

      <div class="max-w-[1440px] mx-auto px-4 md:px-12 py-5 md:py-10">
        
        <!-- Loading Skeleton -->
        <div *ngIf="loading()" class="animate-pulse lg:flex lg:gap-12 relative">
          <div class="lg:w-[58%] space-y-6">
            <div class="w-full aspect-square bg-[#f5f5f7] rounded-[18px]"></div>
            <div class="grid grid-cols-4 gap-4">
              <div class="h-24 bg-[#f5f5f7] rounded-[12px]"></div>
              <div class="h-24 bg-[#f5f5f7] rounded-[12px]"></div>
              <div class="h-24 bg-[#f5f5f7] rounded-[12px]"></div>
              <div class="h-24 bg-[#f5f5f7] rounded-[12px]"></div>
            </div>
          </div>
          <div class="lg:w-[42%] space-y-6">
            <div class="h-8 bg-[#f5f5f7] rounded-full w-3/4"></div>
            <div class="h-12 bg-[#f5f5f7] rounded-full w-1/2"></div>
            <div class="h-40 bg-[#f5f5f7] rounded-[18px]"></div>
          </div>
        </div>

        <!-- Product Not Found -->
        <div *ngIf="!loading() && productNotFound()" class="text-center py-24">
          <div class="w-16 h-16 mx-auto text-[#D4AF37] mb-4">
            <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.5" class="w-full h-full"><path stroke-linecap="round" stroke-linejoin="round" d="M12 22a8 8 0 100-16 8 8 0 000 16zm0-16V2m-3 2h6M9 6l3-4 3 4" /></svg>
          </div>
          <h2 class="font-display font-semibold text-3xl text-[#1d1d1f] mb-3">We could not find this piece</h2>
          <p class="text-sm text-[#7a7a7a] mb-8 max-w-md mx-auto">It is no longer listed, or the link is not complete.</p>
          <a routerLink="/products" class="btn-apple-pill">Explore Collections</a>
        </div>

        <!-- Could not load: a server or connection problem, not a missing product -->
        <div *ngIf="!loading() && loadFailed()" class="text-center py-24" role="alert">
          <h2 class="font-display font-semibold text-3xl text-[#1d1d1f] mb-3">This page did not load</h2>
          <p class="text-sm text-[#6e6e73] mb-8 max-w-md mx-auto">Our server took too long to answer. Please try again in a moment.</p>
          <button type="button" (click)="retryLoad()" class="btn-apple-pill">Try again</button>
        </div>

        <!-- Main Product Content -->
        <div *ngIf="!loading() && product()" class="flex flex-col gap-8 lg:flex-row lg:gap-12 relative lg:items-start">
          
          <!-- LEFT COLUMN: Scrollable Media Gallery + Specifications -->
          <!-- On a phone the two columns dissolve: photo, then price and buttons, then the details. -->
          <div class="contents lg:flex lg:flex-col lg:gap-10 lg:w-[58%]">
            
            <!-- Gallery Container -->
            <div class="order-1 lg:order-none flex flex-col gap-4">
              <div class="flex flex-col md:flex-row gap-4">
                
                <!-- Thumbnails Strip -->
                <div
                  class="order-2 md:order-1 flex md:flex-col gap-3 overflow-x-auto md:overflow-y-auto w-full md:w-24 pb-2 md:pb-0 hide-scrollbar snap-x snap-mandatory shrink-0"
                  role="tablist" aria-label="Media Thumbnails"
                >
                  <!-- Video Thumbnail (if available) -->
                  <div
                    *ngIf="product()?.videoUrl"
                    (click)="scrollToMedia(0)"
                    role="tab"
                    [attr.aria-selected]="selectedMediaIndex() === 0"
                    class="snap-start relative w-20 h-20 md:w-full md:h-24 bg-black rounded-[12px] overflow-hidden border border-[#e0e0e0] cursor-pointer hover:opacity-90 transition-all shrink-0 flex items-center justify-center"
                    [class.!border-2]="selectedMediaIndex() === 0"
                    [class.!border-[#D4AF37]]="selectedMediaIndex() === 0"
                  >
                    <div class="absolute inset-0 bg-black/40 flex items-center justify-center z-10">
                      <svg class="w-6 h-6 text-white drop-shadow-md" fill="currentColor" viewBox="0 0 24 24"><path d="M8 5v14l11-7z" /></svg>
                    </div>
                    <video
                      [src]="product()?.videoUrl"
                      autoplay
                      loop
                      muted
                      playsinline
                      class="w-full h-full object-cover opacity-60"
                    ></video>
                  </div>

                  <!-- Image Thumbnails -->
                  <div
                    *ngFor="
                      let img of product()?.images?.length
                        ? product()?.images
                        : [product()?.imageUrl || ''];
                      let i = index
                    "
                    (click)="scrollToMedia(product()?.videoUrl ? i + 1 : i)"
                    role="tab"
                    [attr.aria-selected]="selectedMediaIndex() === (product()?.videoUrl ? i + 1 : i)"
                    class="snap-start relative w-20 h-20 md:w-full md:h-24 bg-[#f5f5f7] rounded-[12px] overflow-hidden border border-[#e0e0e0] cursor-pointer hover:opacity-90 transition-all shrink-0 flex items-center justify-center p-1.5"
                    [class.!border-2]="selectedMediaIndex() === (product()?.videoUrl ? i + 1 : i)"
                    [class.!border-[#D4AF37]]="selectedMediaIndex() === (product()?.videoUrl ? i + 1 : i)"
                  >
                    <img
                      *ngIf="img"
                      [ngSrc]="img"
                      fill
                      sizes="100px"
                      class="object-contain p-1"
                      [alt]="product()?.name"
                    />
                  </div>
                </div>

                <!-- Main Display Viewport -->
                <div
                  #scrollContainer
                  (scroll)="onGalleryScroll($event)"
                  id="main-media-scroll"
                  class="scroll-smooth order-1 md:order-2 flex-1 relative bg-[#f5f5f7] rounded-[18px] overflow-x-auto overflow-y-hidden snap-x snap-mandatory hide-scrollbar flex items-center border border-[#e0e0e0] aspect-square product-surface-shadow"
                >
                  <!-- Stock & Badge Pill -->
                  <div class="absolute top-5 left-5 z-10 flex flex-col gap-2">
                    <span *ngIf="scarcityLabel(product()) as scarcity" class="bg-white/90 text-[#1d1d1f] text-[11px] font-semibold px-3 py-1 rounded-full border border-[#e0e0e0]">
                      {{ scarcity }}
                    </span>
                    <span *ngIf="product()?.madeToOrder" class="bg-white/90 backdrop-blur-md text-[#1d1d1f] text-[11px] font-semibold px-3 py-1 rounded-full border border-[#e0e0e0]">
                      Made to order
                    </span>
                    <span *ngIf="isSoldOut()" class="bg-[#1d1d1f] text-white text-[11px] font-semibold px-3 py-1 rounded-full">
                      Sold out
                    </span>
                    <span *ngIf="hasCertification('GIA')" class="bg-white/90 backdrop-blur-md text-[#1d1d1f] text-[11px] font-semibold px-3 py-1 rounded-full border border-[#e0e0e0]">
                      GIA Certified
                    </span>
                  </div>

                  <!-- Try It On Button -->
                  <div *ngIf="!loose()" class="absolute bottom-5 right-5 z-10">
                    <button (click)="tryOnOpen.set(true)" class="btn-apple-pill text-xs !py-2 !px-4 !bg-white/90 !text-[#1d1d1f] hover:!bg-white border border-[#e0e0e0] shadow-lg backdrop-blur-md flex items-center gap-2">
                      <span>✨</span> Virtual Try-On
                    </button>
                  </div>

                  <!-- Premium Luxury Video Player -->
                  <div *ngIf="product()?.videoUrl" class="w-full h-full shrink-0 snap-center flex items-center justify-center bg-[#09090b] relative group overflow-hidden">
                    <video
                      #luxuryVideo
                      [src]="product()?.videoUrl"
                      autoplay
                      loop
                      [muted]="isVideoMuted()"
                      playsinline
                      (timeupdate)="onVideoTimeUpdate(luxuryVideo)"
                      (click)="toggleVideoPlay(luxuryVideo)"
                      class="w-full h-full object-contain cursor-pointer"
                    ></video>

                    <!-- Top Floating Badge -->
                    <div class="absolute top-4 right-4 z-20 flex items-center gap-2 pointer-events-none">
                      <span class="bg-black/70 backdrop-blur-md text-[#D4AF37] text-[10px] uppercase tracking-[0.2em] font-semibold px-3 py-1 rounded-full border border-[#D4AF37]/30 shadow-lg flex items-center gap-1.5">
                        <span class="w-1.5 h-1.5 rounded-full bg-[#D4AF37] animate-ping"></span>
                        4K Atelier Film
                      </span>
                    </div>

                    <!-- Center Big Play Indicator when paused -->
                    <div
                      *ngIf="!isVideoPlaying()"
                      (click)="toggleVideoPlay(luxuryVideo)"
                      class="absolute inset-0 bg-black/40 backdrop-blur-[2px] flex items-center justify-center z-20 cursor-pointer animate-fadeIn"
                    >
                      <div class="w-16 h-16 rounded-full bg-white/90 hover:bg-white text-[#1d1d1f] flex items-center justify-center shadow-2xl transition-transform hover:scale-110">
                        <svg class="w-7 h-7 ml-1" fill="currentColor" viewBox="0 0 24 24"><path d="M8 5v14l11-7z"/></svg>
                      </div>
                    </div>

                    <!-- Luxury Frosted Control Pill Bar -->
                    <div class="absolute bottom-4 inset-x-4 md:inset-x-8 z-20 bg-black/70 backdrop-blur-xl border border-white/20 px-4 py-2.5 rounded-full flex items-center gap-3 transition-opacity duration-300 opacity-90 hover:opacity-100 shadow-2xl">
                      
                      <!-- Play/Pause Toggle -->
                      <button
                        (click)="toggleVideoPlay(luxuryVideo)"
                        class="w-7 h-7 rounded-full bg-white/10 hover:bg-white/20 flex items-center justify-center text-white transition-colors"
                        [title]="isVideoPlaying() ? 'Pause' : 'Play'"
                        [attr.aria-label]="isVideoPlaying() ? 'Pause video' : 'Play video'"
                      >
                        <svg *ngIf="isVideoPlaying()" class="w-3.5 h-3.5" fill="currentColor" viewBox="0 0 24 24"><path d="M6 19h4V5H6v14zm8-14v14h4V5h-4z"/></svg>
                        <svg *ngIf="!isVideoPlaying()" class="w-3.5 h-3.5 ml-0.5" fill="currentColor" viewBox="0 0 24 24"><path d="M8 5v14l11-7z"/></svg>
                      </button>

                      <!-- Progress Bar -->
                      <div class="flex-1 flex items-center gap-2">
                        <div class="relative w-full h-1.5 bg-white/20 rounded-full overflow-hidden cursor-pointer" (click)="seekVideo($event, luxuryVideo)">
                          <div class="h-full bg-[#D4AF37] rounded-full transition-all duration-100" [style.width.%]="videoProgress()"></div>
                        </div>
                      </div>

                      <!-- Mute / Unmute Toggle -->
                      <button
                        (click)="toggleVideoMute(luxuryVideo)"
                        class="w-7 h-7 rounded-full bg-white/10 hover:bg-white/20 flex items-center justify-center text-white transition-colors"
                        [title]="isVideoMuted() ? 'Unmute' : 'Mute'"
                        [attr.aria-label]="isVideoMuted() ? 'Unmute video' : 'Mute video'"
                      >
                        <svg *ngIf="isVideoMuted()" class="w-3.5 h-3.5" fill="currentColor" viewBox="0 0 24 24"><path d="M16.5 12c0-1.77-1.02-3.29-2.5-4.03v2.21l2.45 2.45c.03-.2.05-.41.05-.63zm2.5 0c0 .94-.2 1.82-.54 2.64l1.51 1.51C20.63 14.91 21 13.5 21 12c0-4.28-2.99-7.86-7-8.77v2.06c2.89.86 5 3.54 5 6.71zM4.27 3L3 4.27 7.73 9H3v6h4l5 5v-6.73l4.25 4.25c-.67.52-1.42.93-2.25 1.18v2.06c1.38-.31 2.63-.95 3.69-1.81L19.73 21 21 19.73l-9-9L4.27 3zM12 4L9.91 6.09 12 8.18V4z"/></svg>
                        <svg *ngIf="!isVideoMuted()" class="w-3.5 h-3.5" fill="currentColor" viewBox="0 0 24 24"><path d="M3 9v6h4l5 5V4L7 9H3zm13.5 3c0-1.77-1.02-3.29-2.5-4.03v8.05c1.48-.73 2.5-2.25 2.5-4.02zM14 3.23v2.06c2.89.86 5 3.54 5 6.71s-2.11 5.85-5 6.71v2.06c4.01-.91 7-4.49 7-8.77s-2.99-7.86-7-8.77z"/></svg>
                      </button>

                      <!-- Fullscreen Toggle -->
                      <button
                        (click)="toggleVideoFullscreen(luxuryVideo)"
                        class="w-7 h-7 rounded-full bg-white/10 hover:bg-white/20 flex items-center justify-center text-white transition-colors"
                        title="Expand Fullscreen"
                        aria-label="Toggle fullscreen"
                      >
                        <svg class="w-3.5 h-3.5" fill="none" stroke="currentColor" viewBox="0 0 24 24"><path stroke-linecap="round" stroke-linejoin="round" stroke-width="2" d="M4 8V4m0 0h4M4 4l5 5m11-1V4m0 0h-4m4 0l-5 5M4 16v4m0 0h4m-4 0l5-5m11 5l-5-5m5 5v-4m0 4h-4"/></svg>
                      </button>

                    </div>
                  </div>

                  <!-- Image Items -->
                  <div
                    *ngFor="let img of product()?.images || (product()?.imageUrl ? [product()!.imageUrl] : []); let i = index"
                    class="w-full h-full shrink-0 snap-center relative flex items-center justify-center p-8"
                  >
                    <img
                      *ngIf="img"
                      [ngSrc]="img"
                      fill
                      [priority]="i === 0"
                      sizes="(max-width: 768px) 100vw, 50vw"
                      class="object-contain p-4"
                      [alt]="product()?.name"
                    />
                  </div>
                </div>

              </div>
            </div>

            <!-- COMPREHENSIVE PRODUCT SPECIFICATIONS -->
            <div class="order-3 lg:order-none store-utility-card !p-5 md:!p-8 space-y-8">
              
              <!-- Description -->
              <div *ngIf="product()?.description">
                <span class="text-xs uppercase tracking-[0.2em] font-semibold text-[#D4AF37] block mb-1">Description</span>
                <h3 class="font-display font-semibold text-2xl text-[#1d1d1f] mb-3">About {{ product()?.name }}</h3>
                <p class="text-sm text-[#7a7a7a] leading-relaxed font-sans font-light">
                  {{ product()?.description }}
                </p>
              </div>

              <!-- Master Specifications Header -->
              <div>
                <div class="flex items-center justify-between border-b border-[#e0e0e0] pb-4 mb-6">
                  <div>
                    <span class="text-xs uppercase tracking-[0.2em] font-semibold text-[#D4AF37] block mb-1">Details</span>
                    <h3 class="font-display font-semibold text-2xl text-[#1d1d1f]">Specifications</h3>
                  </div>
                  <div class="flex items-center gap-2">
                    <span
                      *ngIf="certificationLabel()"
                      class="bg-[#f5f5f7] border border-[#e0e0e0] text-[#1d1d1f] text-xs font-semibold px-3 py-1 rounded-full"
                      >{{ certificationLabel() }}</span
                    >
                  </div>
                </div>

                <!-- Precious Metal & Physical Specs -->
                <div class="grid grid-cols-1 md:grid-cols-2 gap-x-12 gap-y-3 text-xs mb-8">
                  <div class="flex justify-between py-2 border-b border-[#f0f0f0]" *ngIf="product()?.saleMode">
                    <span class="text-[#7a7a7a]">Sold By</span>
                    <span class="font-semibold text-[#1d1d1f]">{{ saleModeLabel(product()?.saleMode) }}</span>
                  </div>
                  <div class="flex justify-between py-2 border-b border-[#f0f0f0]" *ngIf="product()?.unitPrice && product()?.saleMode !== 'PER_PIECE'">
                    <span class="text-[#7a7a7a]">Unit Price</span>
                    <span class="font-semibold text-[#1d1d1f]">{{ (product()?.unitPrice || 0) | currencyConvert }} {{ unitLabel(product()) }}</span>
                  </div>
                  <div class="flex justify-between py-2 border-b border-[#f0f0f0]" *ngIf="product()?.plainOrStudded">
                    <span class="text-[#7a7a7a]">Jewellery Type</span>
                    <span class="font-semibold text-[#1d1d1f]">{{ plainOrStuddedLabel(product()?.plainOrStudded) }}</span>
                  </div>
                  <div class="flex justify-between py-2 border-b border-[#f0f0f0]" *ngIf="product()?.craft">
                    <span class="text-[#7a7a7a]">Craft</span>
                    <span class="font-semibold text-[#1d1d1f]">{{ product()?.craft }}</span>
                  </div>
                  <div class="flex justify-between py-2 border-b border-[#f0f0f0]" *ngIf="product()?.pieceCount && !hasLotBlock() && !hasRoughBlock() && !hasStrandBlock() && !hasComponentBlock()">
                    <span class="text-[#7a7a7a]">Pieces</span>
                    <span class="font-semibold text-[#1d1d1f]">{{ fmtQty(product()?.pieceCount) }}</span>
                  </div>
                  <div class="flex justify-between py-2 border-b border-[#f0f0f0]" *ngIf="product()?.grossWeight">
                    <span class="text-[#7a7a7a]">Gross Weight</span>
                    <span class="font-semibold text-[#1d1d1f]">{{ product()?.grossWeight }} g</span>
                  </div>
                  <div class="flex justify-between py-2 border-b border-[#f0f0f0]" *ngIf="product()?.metalDetails?.metalType || selectedMetal()">
                    <span class="text-[#7a7a7a]">Metal Alloy</span>
                    <span class="font-semibold text-[#1d1d1f]">{{ selectedMetal()?.name || product()?.metalDetails?.metalType || '18K Solid Gold' }}</span>
                  </div>
                  <div class="flex justify-between py-2 border-b border-[#f0f0f0]" *ngIf="product()?.metalDetails?.metalPurity">
                    <span class="text-[#7a7a7a]">Purity Hallmark</span>
                    <span class="font-semibold text-[#1d1d1f]">{{ product()?.metalDetails?.metalPurity || '750 (18 Karat)' }}</span>
                  </div>
                  <div class="flex justify-between py-2 border-b border-[#f0f0f0]" *ngIf="product()?.metalColor">
                    <span class="text-[#7a7a7a]">Metal Tone</span>
                    <span class="font-semibold text-[#1d1d1f]">{{ product()?.metalColor }}</span>
                  </div>
                  <div class="flex justify-between py-2 border-b border-[#f0f0f0]" *ngIf="product()?.metalDetails?.netWeight">
                    <span class="text-[#7a7a7a]">Net Precious Metal</span>
                    <span class="font-semibold text-[#1d1d1f]">{{ product()?.metalDetails?.netWeight }} g</span>
                  </div>
                  <div class="flex justify-between py-2 border-b border-[#f0f0f0]" *ngIf="product()?.dimensions">
                    <span class="text-[#7a7a7a]">Dimensions</span>
                    <span class="font-semibold text-[#1d1d1f]">{{ product()?.dimensions }}</span>
                  </div>
                  <div class="flex justify-between py-2 border-b border-[#f0f0f0]" *ngIf="product()?.bisHallmark">
                    <span class="text-[#7a7a7a]">Government Hallmark</span>
                    <span class="font-semibold text-emerald-700">✓ BIS Hallmarked (Guaranteed Purity)</span>
                  </div>
                </div>

                <!-- Gemstone & Diamond 4Cs Specs -->
                <div *ngIf="product()?.caratWeight || product()?.clarity || product()?.cut || product()?.species || product()?.originProvenance || product()?.gemGrade">
                  <h4 class="font-semibold text-sm text-[#1d1d1f] uppercase tracking-wider mb-4 pb-2 border-b border-[#e0e0e0]">
                    The stone
                  </h4>
                  <div class="grid grid-cols-1 md:grid-cols-2 gap-x-12 gap-y-3 text-xs mb-8">
                    <div class="flex justify-between py-2 border-b border-[#f0f0f0]" *ngIf="product()?.gemGrade">
                      <span class="text-[#7a7a7a]">Stone Grade</span>
                      <span class="font-semibold text-[#1d1d1f]">{{ gemGradeLabel(product()?.gemGrade) }}</span>
                    </div>
                    <div class="flex justify-between py-2 border-b border-[#f0f0f0]" *ngIf="product()?.species">
                      <span class="text-[#7a7a7a]">Species</span>
                      <span class="font-semibold text-[#1d1d1f]">{{ product()?.species }}</span>
                    </div>
                    <div class="flex justify-between py-2 border-b border-[#f0f0f0]" *ngIf="product()?.variety">
                      <span class="text-[#7a7a7a]">Variety</span>
                      <span class="font-semibold text-[#1d1d1f]">{{ product()?.variety }}</span>
                    </div>
                    <div class="flex justify-between py-2 border-b border-[#f0f0f0]" *ngIf="product()?.shape">
                      <span class="text-[#7a7a7a]">Shape / Cut Style</span>
                      <span class="font-semibold text-[#1d1d1f]">{{ product()?.shape }}</span>
                    </div>
                    <div class="flex justify-between py-2 border-b border-[#f0f0f0]" *ngIf="product()?.caratWeight">
                      <span class="text-[#7a7a7a]">Carat Weight</span>
                      <span class="font-semibold text-[#1d1d1f]">{{ product()?.caratWeight }} ct</span>
                    </div>
                    <div class="flex justify-between py-2 border-b border-[#f0f0f0]" *ngIf="product()?.caratWeight">
                      <span class="text-[#7a7a7a]">Weight in Ratti</span>
                      <span class="font-semibold text-[#1d1d1f]">{{ rattiLine(product()) || '' }}</span>
                    </div>
                    <div class="flex justify-between py-2 border-b border-[#f0f0f0]" *ngIf="product()?.clarity">
                      <span class="text-[#7a7a7a]">Clarity Grade</span>
                      <span class="font-semibold text-[#1d1d1f]">{{ product()?.clarity }}</span>
                    </div>
                    <div class="flex justify-between py-2 border-b border-[#f0f0f0]" *ngIf="product()?.cut">
                      <span class="text-[#7a7a7a]">Cut & Symmetry</span>
                      <span class="font-semibold text-[#1d1d1f]">{{ product()?.cut }}</span>
                    </div>
                    <div class="flex justify-between py-2 border-b border-[#f0f0f0]" *ngIf="product()?.colorHue">
                      <span class="text-[#7a7a7a]">Color Hue</span>
                      <span class="font-semibold text-[#1d1d1f]">{{ product()?.colorHue }}</span>
                    </div>
                    <div class="flex justify-between py-2 border-b border-[#f0f0f0]" *ngIf="product()?.colorTradeTerm">
                      <span class="text-[#7a7a7a]">Trade Color</span>
                      <span class="font-semibold text-[#1d1d1f]">{{ product()?.colorTradeTerm }}</span>
                    </div>
                    <div class="flex justify-between py-2 border-b border-[#f0f0f0]" *ngIf="product()?.measurements">
                      <span class="text-[#7a7a7a]">Measurements</span>
                      <span class="font-semibold text-[#1d1d1f]">{{ product()?.measurements }}</span>
                    </div>
                    <div class="flex justify-between py-2 border-b border-[#f0f0f0]" *ngIf="product()?.treatmentStatus">
                      <span class="text-[#7a7a7a]">Enhancement / Treatment</span>
                      <span class="font-semibold text-[#1d1d1f]">{{ product()?.treatmentStatus }}</span>
                    </div>
                    <div class="flex justify-between py-2 border-b border-[#f0f0f0]" *ngIf="product()?.originProvenance">
                      <span class="text-[#7a7a7a]">Geographic Origin</span>
                      <span class="font-semibold text-[#1d1d1f]">{{ product()?.originProvenance }}</span>
                    </div>
                    <div class="flex justify-between py-2 border-b border-[#f0f0f0]" *ngIf="product()?.labReportNumber">
                      <span class="text-[#7a7a7a]">Lab Report Number</span>
                      <span class="font-semibold text-[#1d1d1f]">{{ product()?.labReportNumber }}</span>
                    </div>
                  </div>
                </div>

                <!-- Certification (operations contract section 2) -->
                <div *ngIf="hasCertificationBlock()" class="mb-8">
                  <h4 class="font-semibold text-sm text-[#1d1d1f] uppercase tracking-wider mb-4 pb-2 border-b border-[#e0e0e0]">
                    Certification
                  </h4>
                  <div class="flex flex-col sm:flex-row gap-6">
                    <!-- Certificate thumbnail -->
                    <button
                      *ngIf="product()?.certificateImage"
                      type="button"
                      (click)="certificateOpen.set(true)"
                      aria-label="View certificate at full size"
                      class="shrink-0 w-full sm:w-40 aspect-[4/3] bg-[#f5f5f7] border border-[#e0e0e0] rounded-[12px] overflow-hidden active-press hover:border-[#D4AF37] transition-colors"
                    >
                      <img
                        [src]="product()?.certificateImage"
                        [alt]="'Certificate for ' + (product()?.name || 'this piece')"
                        class="w-full h-full object-cover"
                        loading="lazy"
                      />
                    </button>

                    <div class="flex-1 grid grid-cols-1 md:grid-cols-2 gap-x-12 gap-y-3 text-xs content-start">
                      <div class="flex justify-between py-2 border-b border-[#f0f0f0]" *ngIf="product()?.certificateLab">
                        <span class="text-[#7a7a7a]">Laboratory</span>
                        <span class="font-semibold text-[#1d1d1f]">{{ product()?.certificateLab }}</span>
                      </div>
                      <div class="flex justify-between py-2 border-b border-[#f0f0f0]" *ngIf="product()?.labReportNumber">
                        <span class="text-[#7a7a7a]">Report Number</span>
                        <span class="font-semibold text-[#1d1d1f] font-mono">{{ product()?.labReportNumber }}</span>
                      </div>
                      <div class="flex justify-between py-2 border-b border-[#f0f0f0]" *ngIf="product()?.treatmentStatus">
                        <span class="text-[#7a7a7a]">Treatment</span>
                        <span class="font-semibold text-[#1d1d1f] text-right">{{ treatmentLabel(product()?.treatmentStatus) }}</span>
                      </div>
                      <div class="flex justify-between py-2 border-b border-[#f0f0f0]" *ngIf="product()?.originProvenance || product()?.mineOrigin">
                        <span class="text-[#7a7a7a]">Origin</span>
                        <span class="font-semibold text-[#1d1d1f] text-right">{{ product()?.originProvenance || product()?.mineOrigin }}</span>
                      </div>
                      <div class="md:col-span-2 pt-2" *ngIf="product()?.labReportNumber">
                        <a
                          routerLink="/verify-certificate"
                          [queryParams]="{ report: product()?.labReportNumber }"
                          class="text-xs font-semibold text-[#D4AF37] hover:underline"
                        >Verify this certificate &rarr;</a>
                      </div>
                    </div>
                  </div>
                </div>


                <!-- Gemstone Lot (contract section 6) -->
                <div *ngIf="hasLotBlock()">
                  <h4 class="font-semibold text-sm text-[#1d1d1f] uppercase tracking-wider mb-4 pb-2 border-b border-[#e0e0e0]">
                    Lot Details
                  </h4>
                  <div class="grid grid-cols-1 md:grid-cols-2 gap-x-12 gap-y-3 text-xs mb-8">
                    <div class="flex justify-between py-2 border-b border-[#f0f0f0]" *ngIf="product()?.pieceCount">
                      <span class="text-[#7a7a7a]">Pieces</span>
                      <span class="font-semibold text-[#1d1d1f]">{{ fmtQty(product()?.pieceCount) }}</span>
                    </div>
                    <div class="flex justify-between py-2 border-b border-[#f0f0f0]" *ngIf="product()?.lotTotalCaratWeight">
                      <span class="text-[#7a7a7a]">Total Weight</span>
                      <span class="font-semibold text-[#1d1d1f]">{{ fmtQty(product()?.lotTotalCaratWeight) }} ct</span>
                    </div>
                    <div class="flex justify-between py-2 border-b border-[#f0f0f0]" *ngIf="product()?.averagePieceWeight">
                      <span class="text-[#7a7a7a]">Average per Piece</span>
                      <span class="font-semibold text-[#1d1d1f]">{{ fmtQty(product()?.averagePieceWeight) }} ct</span>
                    </div>
                    <div class="flex justify-between py-2 border-b border-[#f0f0f0]" *ngIf="product()?.sizeRange">
                      <span class="text-[#7a7a7a]">Size Range</span>
                      <span class="font-semibold text-[#1d1d1f]">{{ product()?.sizeRange }}</span>
                    </div>
                    <div class="flex justify-between py-2 border-b border-[#f0f0f0]" *ngIf="product()?.calibrated != null">
                      <span class="text-[#7a7a7a]">Calibrated</span>
                      <span class="font-semibold text-[#1d1d1f]">{{ product()?.calibrated ? 'Yes' : 'No' }}</span>
                    </div>
                    <div class="flex justify-between py-2 border-b border-[#f0f0f0]" *ngIf="product()?.lotNumber">
                      <span class="text-[#7a7a7a]">Lot Number</span>
                      <span class="font-semibold text-[#1d1d1f]">{{ product()?.lotNumber }}</span>
                    </div>
                  </div>
                </div>

                <!-- Rough & Specimens -->
                <div *ngIf="hasRoughBlock()">
                  <h4 class="font-semibold text-sm text-[#1d1d1f] uppercase tracking-wider mb-4 pb-2 border-b border-[#e0e0e0]">
                    Rough Details
                  </h4>
                  <div class="grid grid-cols-1 md:grid-cols-2 gap-x-12 gap-y-3 text-xs mb-8">
                    <div class="flex justify-between py-2 border-b border-[#f0f0f0]" *ngIf="product()?.roughMaterial">
                      <span class="text-[#7a7a7a]">Material</span>
                      <span class="font-semibold text-[#1d1d1f]">{{ product()?.roughMaterial }}</span>
                    </div>
                    <div class="flex justify-between py-2 border-b border-[#f0f0f0]" *ngIf="product()?.roughWeight">
                      <span class="text-[#7a7a7a]">Rough Weight</span>
                      <span class="font-semibold text-[#1d1d1f]">{{ fmtQty(product()?.roughWeight) }} ct</span>
                    </div>
                    <div class="flex justify-between py-2 border-b border-[#f0f0f0]" *ngIf="product()?.pieceCount">
                      <span class="text-[#7a7a7a]">Pieces</span>
                      <span class="font-semibold text-[#1d1d1f]">{{ fmtQty(product()?.pieceCount) }}</span>
                    </div>
                    <div class="flex justify-between py-2 border-b border-[#f0f0f0]" *ngIf="product()?.lotTotalCaratWeight">
                      <span class="text-[#7a7a7a]">Total Weight</span>
                      <span class="font-semibold text-[#1d1d1f]">{{ fmtQty(product()?.lotTotalCaratWeight) }} ct</span>
                    </div>
                    <div class="flex justify-between py-2 border-b border-[#f0f0f0]" *ngIf="product()?.sizeRange">
                      <span class="text-[#7a7a7a]">Size Range</span>
                      <span class="font-semibold text-[#1d1d1f]">{{ product()?.sizeRange }}</span>
                    </div>
                    <div class="flex justify-between py-2 border-b border-[#f0f0f0]" *ngIf="product()?.lotNumber">
                      <span class="text-[#7a7a7a]">Lot Number</span>
                      <span class="font-semibold text-[#1d1d1f]">{{ product()?.lotNumber }}</span>
                    </div>
                    <div class="flex justify-between py-2 border-b border-[#f0f0f0]" *ngIf="product()?.mineOrigin">
                      <span class="text-[#7a7a7a]">Mine Origin</span>
                      <span class="font-semibold text-[#1d1d1f]">{{ product()?.mineOrigin }}</span>
                    </div>
                    <div class="flex justify-between py-2 border-b border-[#f0f0f0]" *ngIf="product()?.matrixParentRock">
                      <span class="text-[#7a7a7a]">Matrix / Parent Rock</span>
                      <span class="font-semibold text-[#1d1d1f]">{{ product()?.matrixParentRock }}</span>
                    </div>
                    <div class="flex justify-between py-2 border-b border-[#f0f0f0]" *ngIf="product()?.crystalMorphology">
                      <span class="text-[#7a7a7a]">Crystal Morphology</span>
                      <span class="font-semibold text-[#1d1d1f]">{{ product()?.crystalMorphology }}</span>
                    </div>
                    <div class="flex justify-between py-2 border-b border-[#f0f0f0]" *ngIf="product()?.manufacturingStage">
                      <span class="text-[#7a7a7a]">Manufacturing Stage</span>
                      <span class="font-semibold text-[#1d1d1f]">{{ product()?.manufacturingStage }}</span>
                    </div>
                  </div>
                </div>

                <!-- Idols & Carvings -->
                <div *ngIf="hasIdolBlock()">
                  <h4 class="font-semibold text-sm text-[#1d1d1f] uppercase tracking-wider mb-4 pb-2 border-b border-[#e0e0e0]">
                    Idol & Carving Details
                  </h4>
                  <div class="grid grid-cols-1 md:grid-cols-2 gap-x-12 gap-y-3 text-xs mb-8">
                    <div class="flex justify-between py-2 border-b border-[#f0f0f0]" *ngIf="product()?.gemstoneMaterial">
                      <span class="text-[#7a7a7a]">Material</span>
                      <span class="font-semibold text-[#1d1d1f]">{{ product()?.gemstoneMaterial }}</span>
                    </div>
                    <div class="flex justify-between py-2 border-b border-[#f0f0f0]" *ngIf="product()?.subjectDeityName">
                      <span class="text-[#7a7a7a]">Deity</span>
                      <span class="font-semibold text-[#1d1d1f]">{{ product()?.subjectDeityName }}</span>
                    </div>
                    <div class="flex justify-between py-2 border-b border-[#f0f0f0]" *ngIf="product()?.heightInches">
                      <span class="text-[#7a7a7a]">Height</span>
                      <span class="font-semibold text-[#1d1d1f]">{{ fmtQty(product()?.heightInches) }} in</span>
                    </div>
                    <div class="flex justify-between py-2 border-b border-[#f0f0f0]" *ngIf="product()?.carvingStyle">
                      <span class="text-[#7a7a7a]">Carving Style</span>
                      <span class="font-semibold text-[#1d1d1f]">{{ product()?.carvingStyle }}</span>
                    </div>
                    <div class="flex justify-between py-2 border-b border-[#f0f0f0]" *ngIf="product()?.carvingTechnique">
                      <span class="text-[#7a7a7a]">Carving Technique</span>
                      <span class="font-semibold text-[#1d1d1f]">{{ product()?.carvingTechnique }}</span>
                    </div>
                    <div class="flex justify-between py-2 border-b border-[#f0f0f0]" *ngIf="product()?.asana">
                      <span class="text-[#7a7a7a]">Asana</span>
                      <span class="font-semibold text-[#1d1d1f]">{{ product()?.asana }}</span>
                    </div>
                    <div class="flex justify-between py-2 border-b border-[#f0f0f0]" *ngIf="product()?.mudra">
                      <span class="text-[#7a7a7a]">Mudra</span>
                      <span class="font-semibold text-[#1d1d1f]">{{ product()?.mudra }}</span>
                    </div>
                    <div class="flex justify-between py-2 border-b border-[#f0f0f0]" *ngIf="product()?.ayudha">
                      <span class="text-[#7a7a7a]">Ayudha</span>
                      <span class="font-semibold text-[#1d1d1f]">{{ product()?.ayudha }}</span>
                    </div>
                    <div class="flex justify-between py-2 border-b border-[#f0f0f0]" *ngIf="product()?.vahana">
                      <span class="text-[#7a7a7a]">Vahana</span>
                      <span class="font-semibold text-[#1d1d1f]">{{ product()?.vahana }}</span>
                    </div>
                    <div class="flex justify-between py-2 border-b border-[#f0f0f0]" *ngIf="product()?.artistName">
                      <span class="text-[#7a7a7a]">Artist</span>
                      <span class="font-semibold text-[#1d1d1f]">{{ product()?.artistName }}</span>
                    </div>
                  </div>
                </div>

                <!-- Strands & Beads -->
                <div *ngIf="hasStrandBlock()">
                  <h4 class="font-semibold text-sm text-[#1d1d1f] uppercase tracking-wider mb-4 pb-2 border-b border-[#e0e0e0]">
                    Strand Details
                  </h4>
                  <div class="grid grid-cols-1 md:grid-cols-2 gap-x-12 gap-y-3 text-xs mb-8">
                    <div class="flex justify-between py-2 border-b border-[#f0f0f0]" *ngIf="product()?.material">
                      <span class="text-[#7a7a7a]">Bead Material</span>
                      <span class="font-semibold text-[#1d1d1f]">{{ product()?.material }}</span>
                    </div>
                    <div class="flex justify-between py-2 border-b border-[#f0f0f0]" *ngIf="product()?.beadStyle">
                      <span class="text-[#7a7a7a]">Bead Style</span>
                      <span class="font-semibold text-[#1d1d1f]">{{ product()?.beadStyle }}</span>
                    </div>
                    <div class="flex justify-between py-2 border-b border-[#f0f0f0]" *ngIf="product()?.beadSizeMm">
                      <span class="text-[#7a7a7a]">Bead Size</span>
                      <span class="font-semibold text-[#1d1d1f]">{{ fmtQty(product()?.beadSizeMm) }} mm</span>
                    </div>
                    <div class="flex justify-between py-2 border-b border-[#f0f0f0]" *ngIf="product()?.sizeRange">
                      <span class="text-[#7a7a7a]">Size Range</span>
                      <span class="font-semibold text-[#1d1d1f]">{{ product()?.sizeRange }}</span>
                    </div>
                    <div class="flex justify-between py-2 border-b border-[#f0f0f0]" *ngIf="product()?.strandLengthInches">
                      <span class="text-[#7a7a7a]">Strand Length</span>
                      <span class="font-semibold text-[#1d1d1f]">{{ fmtQty(product()?.strandLengthInches) }} in</span>
                    </div>
                    <div class="flex justify-between py-2 border-b border-[#f0f0f0]" *ngIf="product()?.strandCount">
                      <span class="text-[#7a7a7a]">Strands</span>
                      <span class="font-semibold text-[#1d1d1f]">{{ fmtQty(product()?.strandCount) }}</span>
                    </div>
                    <div class="flex justify-between py-2 border-b border-[#f0f0f0]" *ngIf="product()?.pieceCount">
                      <span class="text-[#7a7a7a]">Beads</span>
                      <span class="font-semibold text-[#1d1d1f]">{{ fmtQty(product()?.pieceCount) }}</span>
                    </div>
                    <div class="flex justify-between py-2 border-b border-[#f0f0f0]" *ngIf="product()?.layoutPattern">
                      <span class="text-[#7a7a7a]">Layout Pattern</span>
                      <span class="font-semibold text-[#1d1d1f]">{{ product()?.layoutPattern }}</span>
                    </div>
                  </div>
                </div>

                <!-- Components -->
                <div *ngIf="hasComponentBlock()">
                  <h4 class="font-semibold text-sm text-[#1d1d1f] uppercase tracking-wider mb-4 pb-2 border-b border-[#e0e0e0]">
                    Component Details
                  </h4>
                  <div class="grid grid-cols-1 md:grid-cols-2 gap-x-12 gap-y-3 text-xs mb-8">
                    <div class="flex justify-between py-2 border-b border-[#f0f0f0]" *ngIf="product()?.componentType">
                      <span class="text-[#7a7a7a]">Component Type</span>
                      <span class="font-semibold text-[#1d1d1f]">{{ product()?.componentType }}</span>
                    </div>
                    <div class="flex justify-between py-2 border-b border-[#f0f0f0]" *ngIf="product()?.material">
                      <span class="text-[#7a7a7a]">Material</span>
                      <span class="font-semibold text-[#1d1d1f]">{{ product()?.material }}</span>
                    </div>
                    <div class="flex justify-between py-2 border-b border-[#f0f0f0]" *ngIf="product()?.purity">
                      <span class="text-[#7a7a7a]">Purity</span>
                      <span class="font-semibold text-[#1d1d1f]">{{ product()?.purity }}</span>
                    </div>
                    <div class="flex justify-between py-2 border-b border-[#f0f0f0]" *ngIf="product()?.pieceCount || product()?.quantityPcs">
                      <span class="text-[#7a7a7a]">Pieces</span>
                      <span class="font-semibold text-[#1d1d1f]">{{ fmtQty(product()?.pieceCount || product()?.quantityPcs) }}</span>
                    </div>
                    <div class="flex justify-between py-2 border-b border-[#f0f0f0]" *ngIf="product()?.weightPerPiece">
                      <span class="text-[#7a7a7a]">Weight per Piece</span>
                      <span class="font-semibold text-[#1d1d1f]">{{ fmtQty(product()?.weightPerPiece) }} g</span>
                    </div>
                    <div class="flex justify-between py-2 border-b border-[#f0f0f0]" *ngIf="product()?.totalWeight">
                      <span class="text-[#7a7a7a]">Total Weight</span>
                      <span class="font-semibold text-[#1d1d1f]">{{ fmtQty(product()?.totalWeight) }} g</span>
                    </div>
                    <div class="flex justify-between py-2 border-b border-[#f0f0f0]" *ngIf="product()?.sizeRange">
                      <span class="text-[#7a7a7a]">Size Range</span>
                      <span class="font-semibold text-[#1d1d1f]">{{ product()?.sizeRange }}</span>
                    </div>
                    <div class="flex justify-between py-2 border-b border-[#f0f0f0]" *ngIf="product()?.beadSizeMm">
                      <span class="text-[#7a7a7a]">Bead Size</span>
                      <span class="font-semibold text-[#1d1d1f]">{{ fmtQty(product()?.beadSizeMm) }} mm</span>
                    </div>
                  </div>
                </div>

                <!-- Stone details: one row per stone (position, stone, shape, carat, colour, clarity, cut, lab, certificate) -->
                <div *ngIf="product()?.stoneDetails?.length" class="mb-8">
                  <h4 class="font-semibold text-sm text-[#1d1d1f] uppercase tracking-wider mb-4 pb-2 border-b border-[#e0e0e0]">
                    Stone details
                  </h4>
                  <div class="overflow-x-auto border border-[#e0e0e0] rounded-[12px]">
                    <table class="min-w-full text-xs">
                      <thead class="bg-[#f5f5f7] text-[#7a7a7a]">
                        <tr>
                          <th class="px-3 py-2 text-left font-medium">Position</th>
                          <th class="px-3 py-2 text-left font-medium">Stone</th>
                          <th class="px-3 py-2 text-left font-medium">Shape</th>
                          <th class="px-3 py-2 text-right font-medium">Pcs</th>
                          <th class="px-3 py-2 text-right font-medium">Carat</th>
                          <th class="px-3 py-2 text-left font-medium">Colour</th>
                          <th class="px-3 py-2 text-left font-medium">Clarity</th>
                          <th class="px-3 py-2 text-left font-medium">Cut</th>
                          <th class="px-3 py-2 text-left font-medium">Certificate</th>
                        </tr>
                      </thead>
                      <tbody class="divide-y divide-[#f0f0f0]">
                        <tr *ngFor="let s of product()?.stoneDetails" class="text-[#1d1d1f]">
                          <td class="px-3 py-2 whitespace-nowrap">{{ s.position || '—' }}</td>
                          <td class="px-3 py-2 font-semibold whitespace-nowrap">{{ s.stoneType || 'Stone' }}<span *ngIf="s.origin" class="block font-normal text-[#7a7a7a]">{{ s.origin }}</span><span *ngIf="s.treatment" class="block font-normal text-[#7a7a7a]">{{ s.treatment }}</span></td>
                          <td class="px-3 py-2 whitespace-nowrap">{{ s.shape || '—' }}</td>
                          <td class="px-3 py-2 text-right tabular-nums">{{ s.pieceCount || 1 }}</td>
                          <td class="px-3 py-2 text-right tabular-nums whitespace-nowrap">
                            <ng-container *ngIf="s.caratWeight">{{ s.caratWeight | number:'1.2-3' }} ct<span *ngIf="(s.pieceCount || 1) > 1" class="block text-[#7a7a7a]">each</span></ng-container>
                            <ng-container *ngIf="!s.caratWeight && s.totalCaratWeight">{{ s.totalCaratWeight | number:'1.2-3' }} ct<span *ngIf="(s.pieceCount || 1) > 1" class="block text-[#7a7a7a]">total</span></ng-container>
                            <ng-container *ngIf="!s.caratWeight && !s.totalCaratWeight">—</ng-container>
                          </td>
                          <td class="px-3 py-2 whitespace-nowrap">{{ s.colour || '—' }}</td>
                          <td class="px-3 py-2 whitespace-nowrap">{{ s.clarity || '—' }}</td>
                          <td class="px-3 py-2 whitespace-nowrap">{{ s.cut || '—' }}</td>
                          <td class="px-3 py-2 whitespace-nowrap">
                            <ng-container *ngIf="s.certificateNumber; else labOnly">
                              <a routerLink="/verify-certificate" [queryParams]="{ report: s.certificateNumber }" class="font-semibold text-[#D4AF37] hover:underline" [attr.aria-label]="'Verify certificate ' + s.certificateNumber">{{ s.certificateLab || 'Certificate' }} <span class="font-mono font-normal">{{ s.certificateNumber }}</span></a>
                            </ng-container>
                            <ng-template #labOnly>{{ s.certificateLab || '—' }}</ng-template>
                          </td>
                        </tr>
                      </tbody>
                    </table>
                  </div>
                </div>

                <!-- Diamond Details Table -->
                <div *ngIf="product()?.specifications?.diamondDetails as dd" class="mb-8">
                  <h4 class="font-semibold text-sm text-[#1d1d1f] uppercase tracking-wider mb-4 pb-2 border-b border-[#e0e0e0]">
                    Diamond Setting Details
                  </h4>
                  <div class="overflow-x-auto border border-[#e0e0e0] rounded-[12px]">
                    <table class="w-full text-xs text-left">
                      <thead class="bg-[#f5f5f7] text-[#1d1d1f] font-semibold border-b border-[#e0e0e0]">
                        <tr>
                          <th class="px-4 py-3">Type</th>
                          <th class="px-4 py-3">Shape</th>
                          <th class="px-4 py-3">Weight</th>
                          <th class="px-4 py-3">Color / Clarity</th>
                          <th class="px-4 py-3">Setting</th>
                        </tr>
                      </thead>
                      <tbody class="divide-y divide-[#f0f0f0]">
                        <tr *ngFor="let d of dd">
                          <td class="px-4 py-3 font-semibold text-[#1d1d1f]">{{ d.type }}</td>
                          <td class="px-4 py-3 text-[#7a7a7a]">{{ d.shape }}</td>
                          <td class="px-4 py-3 text-[#1d1d1f] font-medium">{{ d.carat }} ct</td>
                          <td class="px-4 py-3 text-[#7a7a7a]">{{ d.color }} / {{ d.clarity }}</td>
                          <td class="px-4 py-3 text-[#7a7a7a]">{{ d.settingType }}</td>
                        </tr>
                      </tbody>
                    </table>
                  </div>
                </div>

                <!-- Dynamic Additional Specs Catch-all -->
                <div *ngIf="productSpecs().length > 0">
                  <h4 class="font-semibold text-sm text-[#1d1d1f] uppercase tracking-wider mb-4 pb-2 border-b border-[#e0e0e0]">
                    Additional Specifications
                  </h4>
                  <div class="grid grid-cols-1 md:grid-cols-2 gap-x-12 gap-y-2 text-xs">
                    <div *ngFor="let spec of productSpecs()" class="flex justify-between py-2 border-b border-[#f0f0f0]">
                      <span class="text-[#7a7a7a] capitalize">{{ spec.key }}</span>
                      <span class="font-semibold text-[#1d1d1f] text-right">{{ spec.value }}</span>
                    </div>
                  </div>
                </div>

              </div>

            </div>

          </div>

          <!-- RIGHT COLUMN: Sticky Buy & Configurator Box -->
          <div class="order-2 lg:order-none lg:w-[42%] relative">
            <div class="lg:sticky lg:top-[110px] bg-white p-5 md:p-8 rounded-[18px] border border-[#e0e0e0] space-y-6">
              
              <!-- Title & Reviews -->
              <div>
                <div class="flex items-center justify-between mb-2">
                  <span class="text-xs font-semibold uppercase tracking-[0.2em] text-[#D4AF37]">{{ categoryLabels.label(product()?.category) }}</span>
                  <div
                    *ngIf="product()?.rating && (product()?.reviewCount ?? 0) > 0"
                    class="flex items-center gap-1 text-xs text-[#7a7a7a]"
                  >
                    <span class="text-amber-500">{{ starsFor(product()?.rating) }}</span>
                    <span>({{ product()?.reviewCount }} reviews)</span>
                  </div>
                </div>
                <div class="flex items-start justify-between gap-4">
                  <h1 class="font-display font-semibold text-3xl text-[#1d1d1f] leading-tight">
                    {{ product()?.name }}
                  </h1>
                  <button
                    type="button"
                    (click)="toggleWishlist()"
                    [attr.aria-label]="isWishlisted() ? 'Remove from wishlist' : 'Save to wishlist'"
                    [attr.aria-pressed]="isWishlisted()"
                    [title]="isWishlisted() ? 'Remove from wishlist' : 'Save to wishlist'"
                    class="shrink-0 w-10 h-10 rounded-full border flex items-center justify-center transition-colors active-press"
                    [class.border-[#e0e0e0]]="!isWishlisted()"
                    [class.text-[#1d1d1f]]="!isWishlisted()"
                    [class.hover:border-[#D4AF37]]="!isWishlisted()"
                    [class.border-red-200]="isWishlisted()"
                    [class.bg-red-50]="isWishlisted()"
                    [class.text-red-600]="isWishlisted()"
                  >
                    <svg class="w-5 h-5" viewBox="0 0 24 24" [attr.fill]="isWishlisted() ? 'currentColor' : 'none'" stroke="currentColor" stroke-width="1.8">
                      <path stroke-linecap="round" stroke-linejoin="round" d="M4.318 6.318a4.5 4.5 0 000 6.364L12 20.364l7.682-7.682a4.5 4.5 0 00-6.364-6.364L12 7.636l-1.318-1.318a4.5 4.5 0 00-6.364 0z"></path>
                    </svg>
                  </button>
                </div>
              </div>

              <!-- Price Section -->
              <div class="pb-6 border-b border-[#e0e0e0]">
                <div class="flex items-baseline gap-3">
                  <span class="font-sans font-semibold text-3xl text-[#1d1d1f]">
                    {{ currentPriceBreakup()?.total || currentPrice() | currencyConvert }}
                  </span>
                  <span *ngIf="totalSuffix(product())" class="text-sm text-[#7a7a7a]">{{ totalSuffix(product()) }}</span>
                  <span *ngIf="product()?.originalPrice" class="text-base text-[#7a7a7a] line-through">
                    {{ product()?.originalPrice || 0 | currencyConvert }}
                  </span>
                </div>
                <p *ngIf="unitRate(product()) as rate" class="text-sm text-[#7a7a7a] mt-1">
                  {{ rate | currencyConvert }} {{ unitLabel(product()) }}
                </p>
                <p *ngIf="rattiLine(product()) as ratti" class="text-sm text-[#1d1d1f] mt-2">
                  {{ product()?.caratWeight }} ct &middot; {{ ratti }}<ng-container *ngIf="product()?.treatmentStatus"> &middot; Treatment: {{ product()?.treatmentStatus }}</ng-container>
                </p>
                <p class="text-xs text-[#7a7a7a] mt-1">We can arrange any lab certification you need.</p>
                <p *ngIf="makingLine(product()) as making" class="text-sm text-[#1d1d1f] mt-3">
                  <span class="font-semibold">{{ making }}.</span>
                  <span class="text-[#6e6e73]"> We make this piece for you after you order, so it is paid online in advance and cannot be returned.</span>
                </p>

                <!-- Metal-rate priced piece: the stored breakdown from the day's locked board -->
                <ng-container *ngIf="metalRateBreakdown() as pb">
                  <button
                    (click)="togglePriceBreakup()"
                    class="text-xs font-semibold text-[#D4AF37] hover:underline flex items-center gap-1 uppercase tracking-wider mt-3"
                  >
                    <span>How this price is built</span>
                    <span>{{ showPriceBreakup() ? '▲' : '▼' }}</span>
                  </button>
                  <div *ngIf="showPriceBreakup()" class="mt-4 bg-[#f5f5f7] border border-[#e0e0e0] p-4 rounded-[12px] text-xs animate-fadeIn">
                    <table class="w-full">
                      <tbody>
                        <tr class="text-[#7a7a7a]">
                          <td class="py-1.5 pr-3">
                            Metal value
                            <span class="block text-[11px] text-[#a1a1a6]">
                              {{ pb.ratePerGram | currencyConvert }}/g &times; {{ pb.netWeightGrams | number:'1.0-3' }} g<ng-container *ngIf="pb.wastagePct"> + {{ pb.wastagePct | number:'1.0-2' }}% wastage</ng-container>
                            </span>
                          </td>
                          <td class="py-1.5 text-right font-semibold text-[#1d1d1f] align-top whitespace-nowrap">{{ pb.metalValue | currencyConvert }}</td>
                        </tr>
                        <tr class="text-[#7a7a7a]">
                          <td class="py-1.5 pr-3">
                            Making charges
                            <span class="block text-[11px] text-[#a1a1a6]">{{ makingChargeText(pb) }}</span>
                          </td>
                          <td class="py-1.5 text-right font-semibold text-[#1d1d1f] align-top whitespace-nowrap">{{ pb.makingCharges | currencyConvert }}</td>
                        </tr>
                        <tr *ngIf="pb.stoneValue" class="text-[#7a7a7a]">
                          <td class="py-1.5 pr-3">Stones</td>
                          <td class="py-1.5 text-right font-semibold text-[#1d1d1f] whitespace-nowrap">{{ pb.stoneValue | currencyConvert }}</td>
                        </tr>
                        <tr *ngIf="pb.otherCharges" class="text-[#7a7a7a]">
                          <td class="py-1.5 pr-3">Other charges</td>
                          <td class="py-1.5 text-right font-semibold text-[#1d1d1f] whitespace-nowrap">{{ pb.otherCharges | currencyConvert }}</td>
                        </tr>
                        <tr class="border-t border-[#e0e0e0] font-semibold text-sm text-[#1d1d1f]">
                          <td class="pt-2 pr-3">Price</td>
                          <td class="pt-2 text-right text-[#D4AF37] whitespace-nowrap">{{ pb.price | currencyConvert }}</td>
                        </tr>
                      </tbody>
                    </table>
                    <p class="mt-3 pt-3 border-t border-[#e0e0e0] text-[#6e6e73]">
                      Gold rate {{ pb.ratePerGram | currencyConvert }}/g ({{ pb.purity }}) as of {{ pb.pricedAt | date:'d MMM y, h:mm a' }}.
                      <a routerLink="/gold-rate" class="text-[#D4AF37] hover:underline">Today's board</a>
                    </p>
                    <p class="mt-1 text-[#a1a1a6]">Price updates with the daily rate.</p>
                  </div>
                </ng-container>

                <!-- Transparent Price Breakup Accordion -->
                <button
                  *ngIf="hasPriceBreakup()"
                  (click)="togglePriceBreakup()"
                  class="text-xs font-semibold text-[#D4AF37] hover:underline flex items-center gap-1 uppercase tracking-wider mt-3"
                >
                  <span>Detailed Valuation Breakdown</span>
                  <span>{{ showPriceBreakup() ? '▲' : '▼' }}</span>
                </button>

                <div *ngIf="showPriceBreakup() && hasPriceBreakup()" class="mt-4 bg-[#f5f5f7] border border-[#e0e0e0] p-4 rounded-[12px] text-xs space-y-2 animate-fadeIn">
                  <div class="flex justify-between text-[#7a7a7a]">
                    <span>Precious Metal (18K)</span>
                    <span class="font-semibold text-[#1d1d1f]">{{ currentPriceBreakup()!.metal | currencyConvert }}</span>
                  </div>
                  <div class="flex justify-between text-[#7a7a7a]">
                    <span>Gemstones</span>
                    <span class="font-semibold text-[#1d1d1f]">{{ currentPriceBreakup()!.gemstone | currencyConvert }}</span>
                  </div>
                  <div class="flex justify-between text-[#7a7a7a]">
                    <span>Artisanal Making & Setting</span>
                    <span class="font-semibold text-[#1d1d1f]">{{ currentPriceBreakup()!.makingCharges | currencyConvert }}</span>
                  </div>
                  <div class="flex justify-between text-[#7a7a7a]">
                    <span>Tax & Insurance</span>
                    <span class="font-semibold text-[#1d1d1f]">{{ currentPriceBreakup()!.tax | currencyConvert }}</span>
                  </div>
                  <div class="flex justify-between pt-2 border-t border-[#e0e0e0] font-semibold text-sm text-[#1d1d1f]">
                    <span>Total Valuation</span>
                    <span class="text-[#D4AF37]">{{ currentPriceBreakup()!.total | currencyConvert }}</span>
                  </div>
                </div>

                <!-- Share row (growth contract, section 2): quiet ghost pills under the price -->
                <div class="mt-4 flex flex-wrap items-center gap-2">
                  <span class="text-xs text-[#7a7a7a] mr-1">Share</span>
                  <a
                    [href]="whatsappShareUrl()"
                    target="_blank"
                    rel="noopener"
                    class="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-full border border-[#e0e0e0] text-xs font-medium text-[#1d1d1f] hover:border-[#D4AF37] hover:text-[#D4AF37] transition-colors active-press"
                  >
                    <svg class="w-3.5 h-3.5" viewBox="0 0 24 24" fill="currentColor" aria-hidden="true"><path d="M17.5 14.4c-.3-.1-1.8-.9-2-1-.3-.1-.5-.1-.7.1-.2.3-.8 1-.9 1.2-.2.2-.3.2-.6.1-.3-.1-1.3-.5-2.4-1.5-.9-.8-1.5-1.8-1.7-2.1-.2-.3 0-.5.1-.6l.5-.6c.1-.2.2-.3.3-.5.1-.2 0-.4 0-.5l-.9-2.2c-.2-.6-.5-.5-.7-.5h-.6c-.2 0-.5.1-.8.4-.3.3-1 1-1 2.5s1.1 2.9 1.2 3.1c.1.2 2.1 3.2 5.1 4.5.7.3 1.3.5 1.7.6.7.2 1.4.2 1.9.1.6-.1 1.8-.7 2-1.4.2-.7.2-1.3.2-1.4-.1-.2-.3-.2-.6-.3zM12 2a10 10 0 0 0-8.6 15.1L2 22l5-1.3A10 10 0 1 0 12 2zm0 18.2a8.2 8.2 0 0 1-4.2-1.2l-.3-.2-3 .8.8-2.9-.2-.3A8.2 8.2 0 1 1 12 20.2z"/></svg>
                    WhatsApp
                  </a>
                  <button
                    type="button"
                    (click)="copyLink()"
                    class="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-full border border-[#e0e0e0] text-xs font-medium text-[#1d1d1f] hover:border-[#D4AF37] hover:text-[#D4AF37] transition-colors active-press"
                  >
                    <svg class="w-3.5 h-3.5" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" aria-hidden="true"><path stroke-linecap="round" stroke-linejoin="round" d="M13.828 10.172a4 4 0 010 5.656l-3 3a4 4 0 01-5.656-5.656l1.5-1.5M10.172 13.828a4 4 0 010-5.656l3-3a4 4 0 015.656 5.656l-1.5 1.5"/></svg>
                    Copy link
                  </button>
                  <button
                    *ngIf="canNativeShare()"
                    type="button"
                    (click)="nativeShare()"
                    class="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-full border border-[#e0e0e0] text-xs font-medium text-[#1d1d1f] hover:border-[#D4AF37] hover:text-[#D4AF37] transition-colors active-press"
                  >
                    <svg class="w-3.5 h-3.5" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" aria-hidden="true"><path stroke-linecap="round" stroke-linejoin="round" d="M4 12v7a1 1 0 001 1h14a1 1 0 001-1v-7M16 6l-4-4-4 4M12 2v13"/></svg>
                    Share
                  </button>
                </div>
              </div>

              <!-- Configurator Options -->
              <div class="space-y-5">
                
                <!-- Metal Option Chips -->
                <div *ngIf="hasOption('metal')">
                  <span class="text-xs font-semibold text-[#1d1d1f] uppercase tracking-wider block mb-2">Select Metal Alloy</span>
                  <div class="flex flex-wrap gap-2">
                    <button
                      *ngFor="let opt of getOptions('metal')"
                      (click)="selectedMetal.set(opt)"
                      class="px-4 py-2 rounded-full border text-xs font-medium transition-all active-press"
                      [class.bg-[#1d1d1f]]="selectedMetal()?.id === opt.id"
                      [class.text-white]="selectedMetal()?.id === opt.id"
                      [class.border-[#1d1d1f]]="selectedMetal()?.id === opt.id"
                      [class.bg-[#f5f5f7]]="selectedMetal()?.id !== opt.id"
                      [class.text-[#1d1d1f]]="selectedMetal()?.id !== opt.id"
                      [class.border-[#e0e0e0]]="selectedMetal()?.id !== opt.id"
                    >
                      {{ opt.name }}
                    </button>
                  </div>
                </div>

                <!-- Diamond Quality Option Chips -->
                <div *ngIf="hasOption('diamond')">
                  <span class="text-xs font-semibold text-[#1d1d1f] uppercase tracking-wider block mb-2">Diamond Grading</span>
                  <div class="flex flex-wrap gap-2">
                    <button
                      *ngFor="let opt of getOptions('diamond')"
                      (click)="selectedDiamondQuality.set(opt)"
                      class="px-4 py-2 rounded-full border text-xs font-medium transition-all active-press"
                      [class.bg-[#1d1d1f]]="selectedDiamondQuality()?.id === opt.id"
                      [class.text-white]="selectedDiamondQuality()?.id === opt.id"
                      [class.border-[#1d1d1f]]="selectedDiamondQuality()?.id === opt.id"
                      [class.bg-[#f5f5f7]]="selectedDiamondQuality()?.id !== opt.id"
                      [class.text-[#1d1d1f]]="selectedDiamondQuality()?.id !== opt.id"
                      [class.border-[#e0e0e0]]="selectedDiamondQuality()?.id !== opt.id"
                    >
                      {{ opt.name }}
                    </button>
                  </div>
                </div>

                <!-- Ring Size Selector -->
                <div *ngIf="isRingCategory()">
                  <div class="flex justify-between items-center mb-2">
                    <span class="text-xs font-semibold text-[#1d1d1f] uppercase tracking-wider">Ring Size</span>
                    <button (click)="sizeGuideOpen.set(true)" class="text-xs text-[#D4AF37] hover:underline font-semibold">Size Chart</button>
                  </div>
                  <select
                    [ngModel]="selectedSize()"
                    (ngModelChange)="selectedSize.set($event)"
                    aria-label="Ring size"
                    class="w-full bg-[#f5f5f7] border border-[#e0e0e0] rounded-full px-5 py-2.5 text-xs text-[#1d1d1f] focus:outline-none focus:border-[#D4AF37]"
                  >
                    <option [ngValue]="null">Select Ring Size (US)</option>
                    <option *ngFor="let i of ringSizes" [ngValue]="i">
                      Size {{ i }} (US)
                    </option>
                  </select>
                  <p *ngIf="sizeError()" class="text-xs text-red-600 mt-1.5">
                    Please choose a ring size before adding to your bag.
                  </p>
                </div>

                <!-- Pincode Delivery -->
                <div>
                  <span class="text-xs font-semibold text-[#1d1d1f] uppercase tracking-wider block mb-2">Check delivery to your pincode</span>
                  <div class="flex gap-2">
                    <input
                      type="text"
                      [ngModel]="pincode()"
                      (ngModelChange)="pincode.set($event)"
                      placeholder="Pincode"
                      inputmode="numeric"
                      aria-label="Pincode"
                      class="flex-1 bg-[#f5f5f7] border border-[#e0e0e0] rounded-full px-5 py-2 text-xs text-[#1d1d1f] focus:outline-none focus:border-[#D4AF37]"
                    />
                    <button (click)="checkDelivery()" class="btn-apple-pill-secondary text-xs !py-2 !px-4">Check</button>
                  </div>
                  <p *ngIf="deliveryDate()" class="text-xs text-emerald-700 font-semibold mt-2 pl-2">
                    ✓ Estimated delivery by {{ deliveryDate() }}
                  </p>
                </div>

              </div>

              <!-- Action CTAs -->
              <div class="space-y-3 pt-4 border-t border-[#e0e0e0]">
                <button
                  *ngIf="!isSoldOut()"
                  (click)="handleAddToCart()"
                  class="btn-apple-pill w-full !py-3.5 text-sm"
                >
                  Add to Bag
                </button>
                <button
                  *ngIf="!isSoldOut()"
                  (click)="handleBuyNow()"
                  class="btn-apple-pill-secondary w-full !py-3 text-sm"
                >
                  Buy now
                </button>
                <!-- Opens the shop's WhatsApp with this piece named (name, SKU, price, link),
                     so the team knows what is being asked about and where the shopper came from. -->
                <a
                  [href]="enquiryLink()"
                  target="_blank"
                  rel="noopener"
                  class="btn-outline w-full !py-3 text-sm flex items-center justify-center gap-2"
                >
                  <svg class="w-4 h-4" viewBox="0 0 24 24" fill="currentColor" aria-hidden="true"><path d="M17.5 14.4c-.3-.1-1.8-.9-2-1-.3-.1-.5-.1-.7.1-.2.3-.8 1-.9 1.2-.2.2-.3.2-.6.1-.3-.1-1.3-.5-2.4-1.5-.9-.8-1.5-1.8-1.7-2.1-.2-.3 0-.5.1-.6l.5-.6c.1-.2.2-.3.3-.5.1-.2 0-.4 0-.5l-.9-2.2c-.2-.6-.5-.5-.7-.5h-.6c-.2 0-.5.1-.8.4-.3.3-1 1-1 2.5s1.1 2.9 1.2 3.1c.1.2 2.1 3.2 5.1 4.5.7.3 1.3.5 1.7.6.7.2 1.4.2 1.9.1.6-.1 1.8-.7 2-1.4.2-.7.2-1.3.2-1.4-.1-.2-.3-.2-.6-.3zM12 2a10 10 0 0 0-8.6 15.1L2 22l5-1.3A10 10 0 1 0 12 2zm0 18.2a8.2 8.2 0 0 1-4.2-1.2l-.3-.2-3 .8.8-2.9-.2-.3A8.2 8.2 0 1 1 12 20.2z"/></svg>
                  {{ loose() ? 'Ask for a video on WhatsApp' : 'Enquire on WhatsApp' }}
                </a>
                <!-- Most of these stones are bought to be worn: ask for the ring in the same message. -->
                <a
                  *ngIf="loose() && !isSoldOut()"
                  [href]="settingLink()"
                  target="_blank"
                  rel="noopener"
                  class="block text-center text-sm font-medium text-[#D4AF37] hover:underline py-1"
                >
                  Want it set in a ring or pendant? Ask us for a price
                </a>
                <button
                  *ngIf="isSoldOut()"
                  type="button"
                  disabled
                  aria-disabled="true"
                  class="btn-apple-pill w-full !py-3.5 text-sm"
                >
                  Sold out
                </button>
                <!-- Restock notification (out of stock only) -->
                <form
                  *ngIf="isSoldOut()"
                  (ngSubmit)="notifyMe()"
                  class="bg-[#f5f5f7] border border-[#e0e0e0] rounded-[18px] p-4 space-y-3"
                >
                  <span class="text-xs font-semibold text-[#1d1d1f] uppercase tracking-wider block">Notify Me When Restocked</span>
                  <p *ngIf="notifySubscribed()" class="text-xs text-emerald-700 font-semibold">
                    ✓ We will email {{ notifyEmail() }} when this piece is back in stock.
                  </p>
                  <div *ngIf="!notifySubscribed()" class="flex gap-2">
                    <input
                      type="email"
                      name="notifyEmail"
                      [ngModel]="notifyEmail()"
                      (ngModelChange)="notifyEmail.set($event)"
                      placeholder="you@example.com"
                      aria-label="Email address for restock notification"
                      autocomplete="email"
                      required
                      class="flex-1 min-w-0 bg-white border border-[#e0e0e0] rounded-full px-5 py-2 text-xs text-[#1d1d1f] focus:outline-none focus:border-[#D4AF37]"
                    />
                    <button
                      type="submit"
                      [disabled]="notifySubmitting()"
                      class="btn-apple-pill text-xs !py-2 !px-4 !bg-[#1c1c1e] !text-white whitespace-nowrap"
                    >
                      {{ notifySubmitting() ? 'Saving…' : 'Notify me' }}
                    </button>
                  </div>
                </form>

                <!-- Concierge Appointment Strip -->
                <div class="grid gap-2 pt-2" [class.grid-cols-3]="!loose()">
                  <button *ngIf="!loose()" (click)="openStoreVisit()" class="btn-apple-pill-secondary text-xs !py-2 !px-3">
                    💎 In store
                  </button>
                  <button *ngIf="!loose()" (click)="openTryAtHome()" class="btn-apple-pill-secondary text-xs !py-2 !px-3">
                    🏡 Try at Home
                  </button>
                  <button (click)="openVideoConsult()" class="btn-apple-pill-secondary text-xs !py-2 !px-3">
                    📹 {{ loose() ? 'See it on a video call' : 'Video Consult' }}
                  </button>
                </div>
              </div>

              <!-- Trust Guarantee Strip -->
              <div class="grid grid-cols-2 gap-2 text-[11px] text-[#7a7a7a] pt-4 border-t border-[#f0f0f0]">
                <div *ngIf="hasCertification('GIA')" class="flex items-center gap-1.5">
                  <span>💎</span>
                  <span>GIA Lab Certificate</span>
                </div>
                <div *ngIf="returnPolicyDays() as days" class="flex items-center gap-1.5">
                  <span>🔄</span>
                  <a routerLink="/returns" class="underline">{{ days }}-Day Returns</a>
                </div>
              </div>

            </div>
          </div>

        </div>

        <!-- REVIEWS SECTION -->
        <section *ngIf="!loading() && product()" class="mt-20 border-t border-[#e0e0e0] pt-16">
          <div class="flex flex-col sm:flex-row sm:items-center justify-between gap-4 mb-8">
            <div>
              <span class="text-xs uppercase tracking-[0.2em] font-semibold text-[#D4AF37] block mb-1">Reviews</span>
              <h2 class="font-display font-semibold text-3xl text-[#1d1d1f]">What customers say</h2>
            </div>
            <button *ngIf="isAuthenticated()" (click)="showReviewModal.set(true)" class="btn-apple-pill text-xs !py-2.5 !px-5 self-start sm:self-auto">
              Write a Review
            </button>
          </div>

          <div *ngIf="reviews().length === 0" class="store-utility-card p-12 text-center">
            <span class="text-3xl mb-2 block">✦</span>
            <h3 class="font-display font-semibold text-lg text-[#1d1d1f] mb-1">Be the First to Review</h3>
            <p class="text-xs text-[#7a7a7a]">Bought this piece? Tell others how it looks in the hand.</p>
          </div>

          <div *ngIf="reviews().length > 0" class="grid grid-cols-1 md:grid-cols-3 gap-6">
            <article *ngFor="let review of reviews()" class="store-utility-card p-6">
              <div class="flex items-center justify-between mb-3">
                <span class="font-semibold text-sm text-[#1d1d1f]">{{ review.userName || 'Customer' }}</span>
                <div class="text-amber-500 text-xs">
                  {{ '★'.repeat(review.rating) }}{{ '☆'.repeat(5 - review.rating) }}
                </div>
              </div>
              <p class="text-xs text-[#7a7a7a] leading-relaxed font-light">{{ review.comment }}</p>
              <span class="text-[10px] text-[#a1a1a6] mt-4 block">{{ review.createdAt | date:'mediumDate' }}</span>
            </article>
          </div>
        </section>

        <!-- CURATED RECOMMENDATIONS ("YOU MAY ALSO ADORE") -->
        <section *ngIf="!loading() && similarProducts().length > 0" class="mt-20 border-t border-[#e0e0e0] pt-16">
          <div class="flex items-center justify-between mb-8">
            <div>
              <span class="text-xs uppercase tracking-[0.2em] font-semibold text-[#D4AF37] block mb-1">More like this</span>
              <h2 class="font-display font-semibold text-3xl text-[#1d1d1f]">Similar pieces</h2>
            </div>
            <a routerLink="/products" class="text-xs font-semibold text-[#D4AF37] hover:underline uppercase tracking-wider">
              See all &rarr;
            </a>
          </div>

          <div class="grid grid-cols-2 lg:grid-cols-4 gap-3 sm:gap-6">
            <article *ngFor="let prod of similarProducts() | slice:0:4" [routerLink]="['/products', prod.id]" tabindex="-1" class="store-utility-card !p-3 sm:!p-6 cursor-pointer group flex flex-col justify-between">
              <div>
                <div class="relative overflow-hidden aspect-square bg-[#f5f5f7] rounded-[12px] mb-4">
                  <img [ngSrc]="prod.images?.[0] || prod.imageUrl || ''" fill sizes="280px" class="w-full h-full object-cover group-hover:scale-105 transition-transform duration-500" [alt]="prod.name">
                </div>
                <span class="text-[11px] text-[#7a7a7a] uppercase font-mono tracking-wider block mb-1">{{ categoryLabels.label(prod.category) }}</span>
                <h3 class="font-sans font-semibold text-base text-[#1d1d1f] group-hover:text-[#D4AF37] transition-colors mb-2 line-clamp-1"><a [routerLink]="['/products', prod.id]" (click)="$event.stopPropagation()" class="text-inherit">{{ prod.name }}</a></h3>
                <span class="text-sm font-semibold text-[#1d1d1f]">{{ prod.price | currencyConvert }}</span>
              </div>
            </article>
          </div>
        </section>

      </div>

      <!-- Floating Sticky Bar (Mobile / Scroll) -->
      <div *ngIf="product()" class="lg:hidden fixed bottom-0 left-0 w-full bg-[#f5f5f7]/90 backdrop-blur-xl border-t border-[#e0e0e0] py-3 px-4 md:px-12 z-40 flex items-center justify-between gap-3">
        <div class="min-w-0 sm:max-w-md">
          <span class="font-sans font-semibold text-sm text-[#1d1d1f] truncate block">{{ product()?.name }}</span>
          <span class="text-xs font-semibold text-[#D4AF37]">{{ currentPriceBreakup()?.total || currentPrice() | currencyConvert }}</span>
        </div>
        <div class="flex items-center gap-2 shrink-0">
          <a [href]="enquiryLink()" target="_blank" rel="noopener" aria-label="Ask about this piece on WhatsApp" class="btn-apple-pill-secondary text-xs !py-2 !px-4">WhatsApp</a>
          <button *ngIf="!isSoldOut()" (click)="handleAddToCart()" class="btn-apple-pill text-xs !py-2 !px-4">
            Add to Bag
          </button>
          <button *ngIf="isSoldOut()" type="button" disabled aria-disabled="true" class="btn-apple-pill text-xs !py-2 !px-5">
            Sold out
          </button>
        </div>
      </div>


      <!-- Modals -->
      <app-size-guide-modal
        [isOpen]="sizeGuideOpen()"
        (close)="sizeGuideOpen.set(false)"
      ></app-size-guide-modal>

      <!-- Try At Home Modal -->
      <div
        *ngIf="tryAtHomeOpen()"
        class="fixed inset-0 z-50 flex items-center justify-center bg-black/60 backdrop-blur-sm p-4 animate-fade-in"
      >
        <div
          class="bg-white rounded-[18px] w-full max-w-md overflow-hidden shadow-2xl relative"
        >
          <button
            (click)="tryAtHomeOpen.set(false)"
            aria-label="Close"
            class="absolute top-4 right-4 text-[#7a7a7a] hover:text-[#1d1d1f] text-xl z-10"
          >
            &times;
          </button>
          <div
            class="bg-[#f5f5f7] border-b border-[#e0e0e0] text-[#1d1d1f] p-6 text-center"
          >
            <h3 class="font-display font-semibold text-xl text-[#1d1d1f]">Book {{ appointmentType() === 'TRY_AT_HOME' ? 'Try at Home' : (appointmentType() === 'STORE_VISIT' ? 'Store Visit' : 'Video Consult') }}</h3>
          </div>
          <form [formGroup]="appointmentForm" (ngSubmit)="confirmTryAtHome()" class="p-6 space-y-4 max-h-[80vh] overflow-y-auto">
            <p class="text-sm text-[#6e6e73] text-center mb-2">
              {{ appointmentType() === 'TRY_AT_HOME' ? 'Our consultant will bring this jewellery to your doorstep.' : (appointmentType() === 'STORE_VISIT' ? 'A private viewing of this piece at the store of your choice.' : 'Our expert will guide you via WhatsApp Video call.') }}
            </p>

            <div class="flex justify-center gap-2">
              <button *ngFor="let t of appointmentTypes" type="button" (click)="appointmentType.set(t)"
                      class="rounded-full border px-3 py-1.5 text-xs font-medium transition-colors"
                      [ngClass]="appointmentType() === t ? 'bg-[#1d1d1f] text-white border-[#1d1d1f]' : 'bg-white text-[#1d1d1f] border-[#e0e0e0]'">
                {{ t === 'STORE_VISIT' ? 'In store' : (t === 'TRY_AT_HOME' ? 'At home' : 'Video') }}
              </button>
            </div>

            <app-appointment-slot-picker [type]="appointmentType()" (selected)="appointmentSlot.set($event)" />

            <div class="space-y-3 border-t border-[#f0f0f0] pt-4">
              <input type="text" formControlName="name" placeholder="Your Name" aria-label="Your name" class="input-field" required />
              <input type="email" formControlName="email" placeholder="Email Address" aria-label="Email address" class="input-field" required />
              <input type="tel" formControlName="phone" placeholder="Phone Number" aria-label="Phone number" class="input-field" required />
            </div>

            <p *ngIf="appointmentError()" class="text-sm text-red-600">{{ appointmentError() }}</p>

            <button
              type="submit"
              [disabled]="appointmentForm.invalid || !appointmentSlot().slotStart || submittingAppointment()"
              class="btn-apple-pill w-full"
            >
              {{ submittingAppointment() ? 'Booking...' : (appointmentSlot().slotStart ? 'Request appointment' : 'Choose a time slot') }}
            </button>
            <p class="text-[11px] text-[#7a7a7a] text-center">
              Prefer the full form? <a routerLink="/appointments" class="text-[#D4AF37] hover:underline">Book on the appointments page</a>.
            </p>
          </form>
        </div>
      </div>

      <!-- Certificate Modal (full-size certificate image) -->
      <div
        *ngIf="certificateOpen() && product()?.certificateImage"
        class="fixed inset-0 z-50 flex items-center justify-center bg-black/60 backdrop-blur-sm p-4 animate-fade-in"
        (click)="certificateOpen.set(false)"
      >
        <div
          class="bg-white rounded-[18px] w-full max-w-3xl max-h-[90vh] overflow-hidden shadow-2xl relative flex flex-col"
          role="dialog"
          aria-modal="true"
          aria-label="Certificate"
          (click)="$event.stopPropagation()"
        >
          <div class="flex items-center justify-between p-5 border-b border-[#e0e0e0]">
            <div>
              <span class="text-xs uppercase tracking-[0.2em] font-semibold text-[#D4AF37] block">Certification</span>
              <h3 class="font-display font-semibold text-lg text-[#1d1d1f]">
                {{ product()?.certificateLab || 'Laboratory' }}<span *ngIf="product()?.labReportNumber" class="font-sans font-normal text-[#7a7a7a]"> &middot; {{ product()?.labReportNumber }}</span>
              </h3>
            </div>
            <button
              type="button"
              (click)="certificateOpen.set(false)"
              aria-label="Close"
              class="text-[#7a7a7a] hover:text-[#1d1d1f] text-xl active-press"
            >&times;</button>
          </div>
          <div class="bg-[#f5f5f7] p-4 overflow-auto flex items-center justify-center">
            <img
              [src]="product()?.certificateImage"
              [alt]="'Certificate for ' + (product()?.name || 'this piece')"
              class="max-w-full max-h-[70vh] object-contain rounded-[12px]"
            />
          </div>
        </div>
      </div>

      <!-- Write a Review Modal -->
      <div *ngIf="showReviewModal()" class="fixed inset-0 z-50 flex items-center justify-center bg-black/60 backdrop-blur-sm p-4 animate-fade-in">
        <div class="bg-white rounded-[18px] w-full max-w-md overflow-hidden shadow-2xl relative p-6">
          <button (click)="showReviewModal.set(false)" aria-label="Close" class="absolute top-4 right-4 text-[#7a7a7a] hover:text-[#1d1d1f] text-xl z-10">&times;</button>
          <h3 class="font-display font-semibold text-xl mb-4 text-[#1d1d1f]">Write a Review</h3>

          <div class="space-y-4">
            <div>
              <label class="block text-xs font-semibold uppercase tracking-wider text-[#1d1d1f] mb-2">Rating</label>
              <div class="flex gap-2">
                <button *ngFor="let star of [1,2,3,4,5]" (click)="reviewRating.set(star)" [attr.aria-label]="'Rate ' + star + ' out of 5'" class="text-2xl active-press" [class.text-amber-500]="star <= reviewRating()" [class.text-[#e0e0e0]]="star > reviewRating()">
                  ★
                </button>
              </div>
            </div>

            <div>
              <label class="block text-xs font-semibold uppercase tracking-wider text-[#1d1d1f] mb-2">Comment</label>
              <textarea [ngModel]="reviewComment()" (ngModelChange)="reviewComment.set($event)" rows="4" aria-label="Review comment" class="input-field" placeholder="Share your experience..."></textarea>
            </div>

            <button (click)="submitReview()" [disabled]="submittingReview() || !reviewComment()" class="btn-apple-pill w-full">
              {{ submittingReview() ? 'Submitting...' : 'Submit Review' }}
            </button>
          </div>
        </div>
      </div>
      <app-virtual-try-on
        [isOpen]="tryOnOpen()"
        [productImageUrl]="product()?.imageUrl || product()?.images?.[0]"
        [productName]="product()?.name || ''"
        [productCategory]="categoryLabels.label(product()?.category)"
        (closeEvent)="tryOnOpen.set(false)"
      ></app-virtual-try-on>

    </div>
  `,
  styles: [
    `
      :host {
        display: block;
        overflow-x: hidden;
      }
    `,
  ],
})
export class ProductDetailComponent
  implements OnInit, OnDestroy, AfterViewInit
{
  private destroyRef = inject(DestroyRef);
  private productService = inject(ProductService);
  categoryLabels = inject(CategoryLabelService);
  private cartService = inject(CartService);
  private route = inject(ActivatedRoute);
  private router = inject(Router);
  private toastService = inject(ToastService);
  private historyService = inject(HistoryService);
  private settingService = inject(SettingService);
  private platformId = inject(PLATFORM_ID);
  private currencyService = inject(CurrencyService);

  /** Store settings, used to decide which promises may be made. */
  storeSettings: Record<string, string> = {};
  private seoService = inject(SeoService);

  private appointmentService = inject(AppointmentService);
  private fb = inject(FormBuilder);

  appointmentForm: FormGroup = this.fb.group({
    name: ['', Validators.required],
    email: ['', [Validators.required, Validators.email]],
    phone: ['', Validators.required],
  });
  readonly appointmentTypes: AppointmentType[] = ['STORE_VISIT', 'TRY_AT_HOME', 'VIDEO_CONSULT'];
  /** Slot and store chosen in the modal's picker. */
  appointmentSlot = signal<SlotSelection>({ slotStart: null, storeId: null, storeName: null });
  appointmentError = signal<string | null>(null);

  loading = signal(true);
  productNotFound = signal(false);
  /** The product could not be fetched, which says nothing about whether it exists. */
  loadFailed = signal(false);
  submittingAppointment = signal(false);
  appointmentType = signal<'TRY_AT_HOME' | 'STORE_VISIT' | 'VIDEO_CONSULT'>('TRY_AT_HOME');
  tryOnOpen = signal(false);
  product = signal<ProductDetail | null>(null);

  // Reviews & Recommendations
  private authService = inject(AuthService);
  private reviewService = inject(ReviewService);
  private wishlistService = inject(WishlistService);

  isWishlisted = computed(() => {
    const id = this.product()?.id;
    return !!id && this.wishlistService.has(id);
  });

  // Restock notification form (shown only when out of stock)
  notifyEmail = signal('');
  notifySubmitting = signal(false);
  notifySubscribed = signal(false);

  /** Prefill the restock email from the signed-in user, without overwriting what they typed. */
  private prefillNotifyEmail = effect(() => {
    const email = this.authService.currentUser()?.email;
    if (email && !this.notifyEmail()) {
      this.notifyEmail.set(email);
    }
  });
  
  reviews = signal<Review[]>([]);
  similarProducts = signal<Product[]>([]);
  
  showReviewModal = signal(false);
  reviewRating = signal(5);
  reviewComment = signal('');
  submittingReview = signal(false);
  
  isAuthenticated = computed(() => !!this.authService.currentUser());

  // UI State
  selectedMediaIndex = signal<number>(0);
  sizeGuideOpen = signal(false);
  showPriceBreakup = signal(true);
  tryAtHomeOpen = signal(false);
  certificateOpen = signal(false);

  /**
   * Stock at or below zero blocks orders server-side; mirror that here so the
   * page never offers Add to Bag for a piece that cannot be bought. Undefined
   * stock (older DTOs) is treated as purchasable.
   */
  isSoldOut = computed(() => {
    const stock = this.product()?.stock;
    return stock !== undefined && stock !== null && stock <= 0;
  });

  /** The Certification block shows only when the piece carries a certificate record. */
  hasCertificationBlock = computed(() => {
    const p = this.product();
    return !!(p?.labReportNumber || p?.certificateImage || p?.certificateLab);
  });

  // Luxury Video Player State
  isVideoPlaying = signal(true);
  isVideoMuted = signal(true);
  videoProgress = signal(0);

  // Customization
  selectedMetal = signal<CustomizationOption | null>(null);
  selectedDiamondQuality = signal<CustomizationOption | null>(null);
  selectedSize = signal<number | null>(null);
  sizeError = signal(false);

  /**
   * US ring sizes actually manufactured. The selector offered 6-20; US sizing
   * stops around 13, and this app's own size guide lists 5-13. Sizes 14-20
   * were unorderable as labelled.
   */
  readonly ringSizes = [5, 6, 7, 8, 9, 10, 11, 12, 13];

  /** Size as it should appear on the order line, or undefined if N/A. */
  selectedSizeLabel(): string | undefined {
    if (!this.isRingCategory()) return undefined;
    const size = this.selectedSize();
    return size == null ? undefined : `US ${size}`;
  }

  /**
   * A ring cannot be made without a size. This was not checked, so an order
   * could be placed with none and only surface when it reached the workshop.
   */
  private ensureSizeChosen(): boolean {
    if (!this.isRingCategory() || this.selectedSize() != null) {
      this.sizeError.set(false);
      return true;
    }
    this.sizeError.set(true);
    this.toastService.show('Please choose a ring size first.', 'error');
    return false;
  }

  // Delivery
  pincode = signal('');
  deliveryDate = signal<string | null>(null);

  @ViewChild('scrollContainer') scrollContainer!: ElementRef<HTMLDivElement>;

  // Computed Prices
  currentPrice = computed(() => {
    let price = this.product()?.price || 0;
    if (this.selectedMetal()) price += this.selectedMetal()?.priceModifier ?? 0;
    if (this.selectedDiamondQuality())
      price += this.selectedDiamondQuality()?.priceModifier ?? 0;
    return price;
  });

  // Share row (growth contract, section 2)
  /** True only in a browser that implements the Web Share API; set in ngOnInit behind a platform guard. */
  canNativeShare = signal(false);

  /** Absolute product URL: the live origin in the browser, the canonical site origin during SSR. */
  shareUrl = computed(() => {
    const id = this.product()?.id;
    if (!id) return '';
    const path = `/products/${id}`;
    if (isPlatformBrowser(this.platformId) && typeof window !== 'undefined' && window.location?.origin) {
      return `${window.location.origin}${path}`;
    }
    return this.seoService.absoluteUrl(path);
  });

  /** "<name> – <price> <url>" in the shopper's display currency. */
  private shareText = computed(() => {
    const p = this.product();
    if (!p) return '';
    const price = this.currencyService.format(this.currentPriceBreakup()?.total || this.currentPrice());
    return `${p.name} – ${price} ${this.shareUrl()}`.trim();
  });

  whatsappShareUrl = computed(() => `https://wa.me/?text=${encodeURIComponent(this.shareText())}`);

  // Enquiry to the shop (as opposed to sharing with a friend above).
  private wa = inject(WhatsappEnquiryService);

  private enquiryContext = computed(() => {
    const p = this.product();
    if (!p) return null;
    const sku = p.sku || p.specifications?.productDetails?.sku || undefined;
    const price = this.currencyService.format(this.currentPriceBreakup()?.total || this.currentPrice());
    return { kind: 'product' as const, title: p.name, sku, price, url: this.shareUrl() };
  });

  /** A stone on its own: no try-on, no store fitting; offer a video and a setting instead. */
  readonly loose = computed(() => isLooseStone(this.product()));
  readonly rattiLine = rattiLine;
  readonly scarcityLabel = scarcityLabel;

  /** The same enquiry, asking for the stone to be set. */
  settingLink = computed(() => {
    const ctx = this.enquiryContext();
    return this.wa.link(ctx && { ...ctx, notes: ['I would like it set in a ring or pendant. Please tell me the price.'] });
  });

  /** wa.me link to the business number naming this piece; see WhatsappEnquiryService. */
  enquiryLink = computed(() => this.wa.link(this.enquiryContext()));

  /** Keep the floating WhatsApp button in step with the product shown. */
  private publishEnquiryContext = effect(() => this.wa.pageContext.set(this.enquiryContext()));


  copyLink(): void {
    const url = this.shareUrl();
    if (!isPlatformBrowser(this.platformId) || !url) return;
    if (typeof navigator === 'undefined' || !navigator.clipboard?.writeText) {
      this.toastService.show('Copying is not available in this browser', 'error');
      return;
    }
    navigator.clipboard.writeText(url).then(
      () => this.toastService.show('Link copied', 'success'),
      () => this.toastService.show('Could not copy the link', 'error'),
    );
  }

  nativeShare(): void {
    const p = this.product();
    if (!isPlatformBrowser(this.platformId) || !p || typeof navigator === 'undefined' || !navigator.share) return;
    const price = this.currencyService.format(this.currentPriceBreakup()?.total || this.currentPrice());
    navigator
      .share({ title: p.name, text: `${p.name} – ${price}`, url: this.shareUrl() })
      .catch(() => {
        // The shopper closing the share sheet rejects with AbortError; nothing to report.
      });
  }

  // Sale-mode / item-type display helpers (core/product-display) exposed to the template.
  readonly fmtQty = fmtQty;
  readonly unitLabel = unitLabel;
  readonly unitRate = unitRate;
  readonly makingLine = makingLine;
  readonly totalSuffix = totalSuffix;
  readonly gemGradeLabel = gemGradeLabel;
  readonly saleModeLabel = saleModeLabel;
  readonly plainOrStuddedLabel = plainOrStuddedLabel;

  // Item-type spec blocks (INVENTORY-CONTRACT section 6). Each shows only when
  // its own data exists; the lot block yields to the more specific ones because
  // rough parcels and component packs share pieceCount / sizeRange with lots.
  hasRoughBlock = computed(() => {
    const p = this.product();
    return !!(p?.roughMaterial || p?.roughWeight || p?.mineOrigin || p?.matrixParentRock ||
      p?.crystalMorphology || p?.manufacturingStage);
  });
  hasIdolBlock = computed(() => {
    const p = this.product();
    return !!(p?.gemstoneMaterial || p?.subjectDeityName || p?.heightInches || p?.carvingStyle ||
      p?.carvingTechnique || p?.artistName || p?.asana || p?.mudra || p?.ayudha || p?.vahana);
  });
  hasStrandBlock = computed(() => {
    const p = this.product();
    return !!(p?.strandLengthInches || p?.strandCount || p?.beadStyle || p?.layoutPattern ||
      p?.saleMode === 'PER_STRAND');
  });
  hasComponentBlock = computed(() => {
    const p = this.product();
    return !!(p?.componentType || p?.quantityPcs || p?.weightPerPiece || p?.totalWeight);
  });
  /** Same condition as the gemological block's *ngIf in the template. */
  hasGemBlock = computed(() => {
    const p = this.product();
    return !!(p?.caratWeight || p?.clarity || p?.cut || p?.species || p?.originProvenance || p?.gemGrade);
  });

  hasLotBlock = computed(() => {
    const p = this.product();
    if (!p || this.hasRoughBlock() || this.hasComponentBlock() || this.hasStrandBlock()) return false;
    return !!(p.lotTotalCaratWeight || p.averagePieceWeight || p.sizeRange || p.saleMode === 'PER_LOT');
  });

  /**
   * A METAL_RATE piece carries the breakdown the API computed from the day's
   * board; it replaces the legacy priceBreakup reconciliation below for that
   * piece. FIXED pieces never have one and keep the old behaviour.
   */
  metalRateBreakdown = computed<PriceBreakdown | null>(() => {
    const p = this.product();
    if (!p || p.pricingMode !== 'METAL_RATE' || !p.priceBreakdown) return null;
    return p.priceBreakdown;
  });

  /** "₹850/g on 8.5 g", "12% of metal value" or "Fixed" for the making-charge line. */
  makingChargeText(pb: PriceBreakdown): string {
    const value = Number(pb.makingChargeValue) || 0;
    switch (pb.makingChargeType) {
      case 'PER_GRAM':
        return `${this.currencyService.format(value)}/g on ${Number(pb.netWeightGrams).toLocaleString('en-IN', { maximumFractionDigits: 3 })} g`;
      case 'PERCENT':
        return `${value.toLocaleString('en-IN', { maximumFractionDigits: 2 })}% of metal value`;
      default:
        return 'Fixed';
    }
  }

  currentPriceBreakup = computed(() => {
    const base = this.product()?.priceBreakup;
    if (!base) return null;

    let metalPrice = base.metal || 0;
    let gemstonePrice = base.gemstone || 0;
    let makingCharges = base.makingCharges || 0;

    // Adjust logic based on modifiers
    if (this.selectedMetal())
      metalPrice += this.selectedMetal()?.priceModifier ?? 0;
    if (this.selectedDiamondQuality())
      gemstonePrice += this.selectedDiamondQuality()?.priceModifier ?? 0;

    const baseProductPrice = this.product()?.price || 0;
    let calculatedSubtotal = metalPrice + gemstonePrice + makingCharges;

    // If the calculated subtotal is wildly incorrect (e.g., missing components),
    // or if it's completely 0 but the product has a price,
    // we should override the breakup logic to match the trusted base product price.
    // When the stored breakup is missing or does not reconcile with the price,
    // the components are not known. This used to invent one -- assigning the
    // whole price to "gemstone" and showing making charges as zero -- under a
    // heading reading "Detailed Valuation Breakdown". For jewellery, making
    // charges are the single most scrutinised component, and a manufactured
    // zero is a price-transparency failure rather than a display nicety.
    //
    // Mark it unavailable instead, so the template can omit the breakdown and
    // show only the price, which is the part we actually know.
    const breakupIsUsable =
      calculatedSubtotal > 0 &&
      (baseProductPrice === 0 ||
        Math.abs(calculatedSubtotal - baseProductPrice) <= baseProductPrice * 0.1);

    if (!breakupIsUsable) {
        gemstonePrice = 0;
        metalPrice = 0;
        makingCharges = 0;
        calculatedSubtotal = baseProductPrice;
    }

    // Tax calculation
    const tax = base.tax || Math.round(calculatedSubtotal * 0.03);

    // We must ensure the final total strictly equals the subtotal + tax.
    // Overriding this with a wrong `base.total` from the backend creates a mathematically impossible UI.
    const total = calculatedSubtotal + tax;

    return {
      // False when the components could not be reconciled with the price.
      available: breakupIsUsable,
      metal: metalPrice,
      gemstone: gemstonePrice,
      makingCharges: makingCharges,
      tax,
      total: total,
    };
  });

  productSpecs = computed(() => {
    const p = this.product();
    if (!p) return [];

    // Ignore system fields and fields that are already displayed elsewhere
    const ignoredKeys = [
      'id',
      'name',
      'description',
      'price',
      'category',
      'imageUrl',
      'images',
      'videoUrl',
      'seoTitle',
      'seoDescription',
      'seoQualifiers',
      'stock',
      'originalPrice',
      'reviewCount',
      'priceBreakup',
      'customizationOptions',
      'specifications',
      'metalDetails',
      'stoneDetails',
      'createdAt',
      'updatedAt',
      'stoneDetailIds',
      'occasions',
      'styles',
      'ogImage',
      // Internal or duplicate fields to hide from visual specs list
      'subCategory',
      'subcategory',
      'isVerified',
      'inventoryOwnership',
      'bisHallmark',
      'stockStatus',
      'sku',
      'huid',
      'rating',
      'certifications',
      // Catalogue flags and pricing inputs. They are facts about how the shop
      // runs the listing, not about the piece, and the price breakdown already
      // has its own panel. "Featured: No", "Published: Yes" and "Pricing Mode:
      // FIXED" were showing to customers.
      'featured',
      'published',
      'excludeFromFeeds',
      'returnable',
      'calibrated',
      'pricingMode',
      'pricingMetal',
      'pricingPurity',
      'pricingNetWeightGrams',
      'makingChargeType',
      'makingChargeValue',
      'wastagePct',
      'stoneValue',
      'otherCharges',
      'metalRateUsed',
      'pricedAt',
      'priceBreakdown',
      // Business-internal data. The API no longer sends these to shoppers; the
      // list stays as a second line of defence.
      'costPrice',
      'costUpdatedAt',
      'internalNotes',
      'supplierName',
      'supplierCode',
      'returnDueDate',
      'commissionPercentage',
      'currentLocation',
      'erpMaterialCode',
      'purchaseDate',
      'acquisitionCost',
      'yieldEstimate',
      'wastageLog',
      'manufacturingStage',
      'reorderPointAlert',
      'vendorInformation',
      'minOrderQuantity',
      'hsnCode',
      ...(this.hasGemBlock() ? GEM_KEYS : []),
      // Rendered as dedicated rows in Master Specifications
      'saleMode',
      'unitPrice',
      'pieceCount',
      'craft',
      'plainOrStudded',
      'gemGrade',
      ...(this.hasLotBlock() ? LOT_KEYS : []),
      ...(this.hasRoughBlock() ? ROUGH_KEYS : []),
      ...(this.hasIdolBlock() ? IDOL_KEYS : []),
      ...(this.hasStrandBlock() ? STRAND_KEYS : []),
      ...(this.hasComponentBlock() ? COMPONENT_KEYS : []),
    ];

    const specs: { key: string; value: any }[] = [];

    Object.entries(p).forEach(([key, value]) => {
      if (
        !ignoredKeys.includes(key) &&
        value !== null &&
        value !== undefined &&
        value !== '' &&
        value !== false
      ) {
        // Ignore empty arrays or empty objects
        if (Array.isArray(value) && value.length === 0) return;
        if (typeof value === 'object' && Object.keys(value).length === 0)
          return;

        // Convert booleans to Yes/No
        const displayValue =
          typeof value === 'boolean' ? (value ? 'Yes' : 'No') : value;
        specs.push({ key: this.formatKey(key), value: displayValue });
      }
    });
    return specs;
  });

  ngOnInit(): void {
    this.settingService
      .getSettings()
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe((s) => (this.storeSettings = s || {}));

    // `navigator` does not exist during SSR; only probe for the Web Share API in a browser.
    if (isPlatformBrowser(this.platformId) && typeof navigator !== 'undefined' && typeof navigator.share === 'function') {
      this.canNativeShare.set(true);
    }

    this.route.params.subscribe((p) => {
      if (p['id']) {
        this.loadProduct(p['id']);
        this.loadReviews(p['id']);
        this.loadSimilarProducts(p['id']);
        
        // Log view if authenticated
        if (this.isAuthenticated()) {
           this.productService.logProductView(p['id']).subscribe();
        }
      }
    });

    this.route.queryParams.subscribe((q) => {
      if (q['size']) {
        this.selectedSize.set(Number(q['size']));
      }
    });
  }

  loadReviews(productId: string) {
    this.reviewService.getProductReviews(productId, 0, 10).subscribe({
      next: (res) => this.reviews.set(res.content),
      error: (err) => console.error('Failed to load reviews', err)
    });
  }

  loadSimilarProducts(productId: string) {
    this.productService.getSimilarProducts(productId).subscribe({
      next: (res) => this.similarProducts.set(res.content),
      error: (err) => console.error('Failed to load similar products', err)
    });
  }

  submitReview() {
    if (!this.product()) return;
    this.submittingReview.set(true);
    
    const newReview: Review = {
       rating: this.reviewRating(),
       comment: this.reviewComment(),
       productId: this.product()!.id!
    };
    
    this.reviewService.submitReview(newReview).subscribe({
       next: () => {
           // Not added to the list: a review is shown only after staff approve it.
           this.showReviewModal.set(false);
           this.reviewComment.set('');
           this.reviewRating.set(5);
           this.toastService.show('Thank you. Your review will appear once it has been approved.', 'success');
           this.submittingReview.set(false);
       },
       error: (err) => {
           this.toastService.show(err.error?.message || 'Failed to submit review.', 'error');
           this.submittingReview.set(false);
       }
    });
  }

  ngOnDestroy(): void {
    this.wa.pageContext.set(null);
  }

  retryLoad(): void {
    this.loadProduct(this.route.snapshot.params['id']);
  }

  private loadProduct(id: string): void {
    this.loading.set(true);
    this.productNotFound.set(false);
    this.loadFailed.set(false);
    const missing = (e: unknown) => e instanceof HttpErrorResponse && (e.status === 404 || e.status === 400);
    this.productService.getProductById(id).pipe(
      // A restarting or busy server answers a moment later; only a missing product is final.
      retry({ count: isPlatformBrowser(this.platformId) ? 2 : 0, delay: (e, n) => (missing(e) ? throwError(() => e) : timer(n * 1500)) }),
    ).subscribe({
      next: (data) => {
        this.product.set(data);
        this.historyService.add(data);
        this.loading.set(false);

        // Update SEO Tags
        const productUrl = this.seoService.absoluteUrl(`/products/${data.id}`);
        this.seoService.updateTags({
          title: `${data.name} | Caratloop`,
          description: data.description || `Buy ${data.name} online at Caratloop.`,
          image: data.imageUrl || (data.images && data.images.length > 0 ? data.images[0] : ''),
          url: productUrl,
          type: 'product',
        });
        this.seoService.setProductMeta(data.price, 'INR');

        if (data.customizationOptions) {
          this.selectedMetal.set(
            data.customizationOptions.find(
              (o) => o.type === 'metal' && o.priceModifier === 0,
            ) || null,
          );
          this.selectedDiamondQuality.set(
            data.customizationOptions.find(
              (o) => o.type === 'diamond' && o.priceModifier === 0,
            ) || null,
          );
        }
        const sku = data.sku || data.specifications?.productDetails?.sku;
        const categoryLabel = this.categoryLabels.label(data.category);
        const images = (data.images?.length ? data.images : [data.imageUrl])
          .map((img) => this.seoService.absoluteUrl(img))
          .filter((img) => !!img);
        const material = productMaterial(data);
        const schema: { offers: Record<string, unknown>; [key: string]: unknown } = {
          '@context': 'https://schema.org/',
          '@type': 'Product',
          name: data.name,
          image: images,
          description: data.description || data.name,
          sku,
          mpn: sku,
          brand: { '@type': 'Brand', name: 'Caratloop' },
          category: categoryLabel || undefined,
          material: material || undefined,
          additionalProperty: productProperties(data),
          offers: {
            '@type': 'Offer',
            url: productUrl,
            priceCurrency: 'INR',
            price: data.price,
            priceValidUntil: isoDateDaysFromNow(30),
            availability: data.madeToOrder
              ? 'https://schema.org/MadeToOrder'
              : soldOut(data)
                ? 'https://schema.org/OutOfStock'
                : 'https://schema.org/InStock',
            itemCondition: 'https://schema.org/NewCondition',
            seller: { '@type': 'Organization', name: 'Caratloop' },
          },
        };

        // A MerchantReturnPolicy declaring a free 30-day window was emitted for
        // every product while no returns policy existed anywhere on the site.
        // Only declare it once the business has actually published one.
        const returnDays = this.returnPolicyDays();
        if (returnDays) {
          (schema.offers as any).hasMerchantReturnPolicy = {
            '@type': 'MerchantReturnPolicy',
            applicableCountry: 'IN',
            returnPolicyCategory:
              'https://schema.org/MerchantReturnFiniteReturnWindow',
            merchantReturnDays: returnDays,
            returnMethod: 'https://schema.org/ReturnByMail',
          };
        }

        // Emit aggregateRating only when the product genuinely has one.
        // A hardcoded 4.8 with an invented count is a fake review signal to
        // Google and a misrepresentation to shoppers.
        if (data.rating && data.reviewCount && data.reviewCount > 0) {
          (schema as any).aggregateRating = {
            '@type': 'AggregateRating',
            ratingValue: String(data.rating),
            reviewCount: data.reviewCount,
          };
        }
        this.seoService.setJsonLd(schema);

        // Home > category > product. The category crumb links to the listing
        // filtered the same way the header does (?category=<slug>).
        const crumbs: { name: string; url: string }[] = [
          { name: 'Home', url: this.seoService.absoluteUrl('/') },
        ];
        if (data.category) {
          crumbs.push({
            name: categoryLabel || data.category,
            url: this.seoService.absoluteUrl('/products?category=' + encodeURIComponent(data.category)),
          });
        }
        crumbs.push({ name: data.name, url: productUrl });
        this.seoService.setJsonLd(
          {
            '@context': 'https://schema.org',
            '@type': 'BreadcrumbList',
            itemListElement: crumbs.map((crumb, index) => ({
              '@type': 'ListItem',
              position: index + 1,
              name: crumb.name,
              item: crumb.url,
            })),
          },
          'breadcrumb',
        );
      },
      error: (e) => {
        this.loading.set(false);
        (missing(e) ? this.productNotFound : this.loadFailed).set(true);
      },
    });
  }

  /**
   * True only when the product actually records this lab's certificate.
   * The badges used to render unconditionally, so uncertified stock carried a
   * "GIA Certified" mark -- misrepresentation, and for BIS an offence under
   * the BIS Act once hallmarking became mandatory.
   */
  /** Published return window, in days. Null until the business sets one. */
  returnPolicyDays(): number | null {
    const raw = this.storeSettings?.['returnPolicyDays'];
    const n = raw ? parseInt(String(raw), 10) : NaN;
    return Number.isFinite(n) && n > 0 ? n : null;
  }

  hasCertification(lab: string): boolean {
    const certs = this.product()?.certifications;
    if (!certs || !certs.length) return false;
    return certs.some((c) => (c || '').toUpperCase().includes(lab.toUpperCase()));
  }

  /** Label naming only the accreditations this piece genuinely holds. */
  certificationLabel(): string {
    const held: string[] = [];
    if (this.hasCertification('GIA')) held.push('GIA');
    if (this.hasCertification('IGI')) held.push('IGI');
    if (this.product()?.bisHallmark) held.push('BIS Hallmarked');
    return held.join(' · ');
  }

  /**
   * Treatment status in plain words. Lab codes (NONE, HEATED, NO_INDICATION ...)
   * are mapped; anything else is shown as entered, with underscores spaced.
   */
  treatmentLabel(status?: string | null): string {
    const raw = (status || '').trim();
    if (!raw) return '';
    const key = raw.toUpperCase().replace(/[\s-]+/g, '_');
    const plain: Record<string, string> = {
      NONE: 'No treatment detected',
      UNTREATED: 'No treatment detected',
      UNHEATED: 'Unheated, no treatment',
      NO_HEAT: 'Unheated, no treatment',
      NO_INDICATION: 'No indication of treatment',
      NO_INDICATION_OF_HEATING: 'No indication of heating',
      HEATED: 'Heated (standard heat treatment)',
      HEAT: 'Heated (standard heat treatment)',
      HEATED_ONLY: 'Heated only, no other treatment',
      MINOR: 'Minor clarity enhancement',
      MODERATE: 'Moderate clarity enhancement',
      SIGNIFICANT: 'Significant clarity enhancement',
      OILED: 'Oiled (traditional clarity enhancement)',
      FILLED: 'Fracture filled',
      GLASS_FILLED: 'Glass filled',
      IRRADIATED: 'Irradiated',
      DIFFUSED: 'Surface diffused',
      DYED: 'Dyed',
      COATED: 'Coated',
      LAB_GROWN: 'Laboratory grown',
      NATURAL: 'Natural, no treatment recorded',
      UNKNOWN: 'Treatment not determined',
    };
    if (plain[key]) return plain[key];
    const spaced = raw.replace(/_/g, ' ').toLowerCase();
    return spaced.charAt(0).toUpperCase() + spaced.slice(1);
  }

  /** Star glyphs for a real rating; never a fixed five. */
  starsFor(rating?: number | null): string {
    const r = Math.max(0, Math.min(5, Math.round(rating ?? 0)));
    return '★'.repeat(r) + '☆'.repeat(5 - r);
  }

  handleAddToCart(): void {
    if (this.product()) {
      if (!this.ensureSizeChosen()) return;

      const options = {
        metal: this.selectedMetal()?.name,
        diamond: this.selectedDiamondQuality()?.name,
        // Collected by the selector above and carried by CartItemOptions, but
        // never sent -- so every ring was ordered without a size.
        size: this.selectedSizeLabel(),
        price: this.currentPrice(),
        product: this.product(),
      };
      this.cartService
        .addToCart(this.product()!.id, 1, options)
        .subscribe(() => {
          this.toastService.show('Added to Shopping Bag', 'success');
        });
    }
  }

  handleBuyNow(): void {
    if (this.product()) {
      if (!this.ensureSizeChosen()) return;

      const options = {
        metal: this.selectedMetal()?.name,
        diamond: this.selectedDiamondQuality()?.name,
        size: this.selectedSizeLabel(),
        price: this.currentPrice(),
        product: this.product(),
      };
      this.cartService
        .addToCart(this.product()!.id, 1, options)
        .subscribe(() => {
          this.router.navigate(['/cart']);
        });
    }
  }

  togglePriceBreakup() {
    this.showPriceBreakup.set(!this.showPriceBreakup());
  }

  private http = inject(HttpClient);

  notifyMe(): void {
    const productId = this.product()?.id;
    if (!productId || this.notifySubmitting()) return;

    const email = this.notifyEmail().trim();
    if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email)) {
      this.toastService.show('Please enter a valid email address.', 'error');
      return;
    }

    this.notifySubmitting.set(true);
    this.http.post(`${environment.apiUrl}/notifications/stock`, { email, productId }).subscribe({
      next: () => {
        this.notifySubmitting.set(false);
        this.notifySubscribed.set(true);
        this.toastService.show('We will notify you when this item is back in stock!', 'success');
      },
      error: () => {
        this.notifySubmitting.set(false);
        this.toastService.show('Failed to subscribe. Please try again.', 'error');
      }
    });
  }

  toggleWishlist(): void {
    const productId = this.product()?.id;
    if (!productId) return;

    if (!this.authService.isAuthenticated()) {
      this.toastService.show('Sign in to save items', 'info');
      this.router.navigate(['/login'], { queryParams: { returnUrl: this.router.url } });
      return;
    }

    const wasSaved = this.wishlistService.has(productId);
    this.wishlistService.toggle(productId).subscribe({
      next: () => {
        this.toastService.show(wasSaved ? 'Removed from wishlist' : 'Saved to wishlist', 'success');
      },
      error: () => {
        this.toastService.show('Could not update your wishlist', 'error');
      }
    });
  }
  openStoreVisit() {
    this.openAppointment('STORE_VISIT');
  }

  openTryAtHome() {
    this.openAppointment('TRY_AT_HOME');
  }

  openVideoConsult() {
    this.openAppointment('VIDEO_CONSULT');
  }

  private openAppointment(type: AppointmentType) {
    this.appointmentType.set(type);
    this.appointmentSlot.set({ slotStart: null, storeId: null, storeName: null });
    this.appointmentError.set(null);
    this.tryAtHomeOpen.set(true);
    const user = this.authService.currentUser();
    this.appointmentForm.reset({
      name: user ? `${user.firstName || ''} ${user.lastName || ''}`.trim() : '',
      email: user?.email || '',
      phone: user?.phone || '',
    });
  }

  confirmTryAtHome() {
    const slot = this.appointmentSlot();
    if (this.appointmentForm.invalid || !slot.slotStart) return;

    this.submittingAppointment.set(true);
    this.appointmentError.set(null);

    const productId = this.product()?.id;
    const formData = this.appointmentForm.value;
    const productName = this.product()?.name;

    this.appointmentService.createAppointment({
      name: formData.name,
      email: formData.email,
      phone: formData.phone,
      appointmentType: this.appointmentType(),
      slotStart: slot.slotStart,
      storeId: slot.storeId,
      productId: productId,
      notes: productName ? `Interested in: ${productName}` : undefined,
    }).subscribe({
      next: () => {
        this.submittingAppointment.set(false);
        this.tryAtHomeOpen.set(false);
        this.toastService.show('Appointment requested. We will confirm the slot shortly.', 'success');
      },
      error: (err) => {
        this.submittingAppointment.set(false);
        this.appointmentError.set(err?.error?.message || 'Failed to book the appointment. Please try again.');
      }
    });
  }

  checkDelivery() {
    if (this.pincode().length < 6)
      return this.toastService.show(
        'Please enter a valid 6-digit pincode',
        'error',
      );
    this.toastService.show('Checking availability...', 'info');

    this.productService.checkDeliveryAvailability(this.pincode(), this.product()?.id).subscribe({
      next: (response) => {
        if (response.available) {
          this.deliveryDate.set(response.estimatedDate || 'Available');
          this.toastService.show(
            response.message || 'Delivery available',
            'success',
          );
        } else {
          this.deliveryDate.set(null);
          this.toastService.show(
            response.message || 'Delivery not available',
            'error',
          );
        }
      },
      error: () => {
        this.deliveryDate.set(null);
        this.toastService.show('Could not check delivery', 'error');
      },
    });
  }

  isRingCategory(): boolean {
    const cat = this.product()?.category;
    if (!cat) return false;
    return RING_CATEGORIES.some((c) => cat.includes(c));
  }

  // Helpers
  hasPriceBreakup(): boolean {
    // A metal-rate piece shows its own breakdown table instead.
    if (this.metalRateBreakdown()) return false;
    const pb = this.product()?.priceBreakup;
    if (!pb) return false;

    // Some component data must exist...
    const hasData =
      pb.metal > 0 || pb.gemstone > 0 || pb.makingCharges > 0 || pb.total > 0;
    if (!hasData) return false;

    // ...and it must reconcile with the price. currentPriceBreakup() reports
    // `available: false` when it does not, and the breakdown is then hidden
    // rather than shown with invented components.
    return this.currentPriceBreakup()?.available === true;
  }

  hasOption(t: string) {
    return !!this.product()?.customizationOptions?.some((o) => o.type === t);
  }
  getOptions(t: string) {
    return (
      this.product()?.customizationOptions?.filter((o) => o.type === t) || []
    );
  }
  formatKey(k: string) {
    return k.replace(/([A-Z])/g, ' $1').trim();
  }

  ngAfterViewInit() {
    // Left empty for now. Can be removed later if not needed by other logic.
  }

  scrollToMedia(index: number) {
    this.selectedMediaIndex.set(index);
    if (!this.scrollContainer?.nativeElement) return;

    const container = this.scrollContainer.nativeElement;
    const width = container.offsetWidth;

    container.scrollTo({
      left: width * index,
      behavior: 'smooth',
    });
  }

  onGalleryScroll(event: Event) {
    const container = event.target as HTMLElement;
    // Use clientWidth for more accuracy in layout calculations
    const width = container.clientWidth;
    if (width === 0) return;

    // Added a small threshold to prevent "flickering" between indices
    const scrollPos = container.scrollLeft + width / 2;
    const index = Math.floor(scrollPos / width);

    if (this.selectedMediaIndex() !== index) {
      this.selectedMediaIndex.set(index);
    }
  }

  // Luxury Video Player Methods
  toggleVideoPlay(video: HTMLVideoElement) {
    if (!video) return;
    if (video.paused) {
      video.play().then(() => this.isVideoPlaying.set(true)).catch(() => {});
    } else {
      video.pause();
      this.isVideoPlaying.set(false);
    }
  }

  toggleVideoMute(video: HTMLVideoElement) {
    if (!video) return;
    video.muted = !video.muted;
    this.isVideoMuted.set(video.muted);
  }

  onVideoTimeUpdate(video: HTMLVideoElement) {
    if (!video || !video.duration) return;
    this.videoProgress.set((video.currentTime / video.duration) * 100);
  }

  seekVideo(event: MouseEvent, video: HTMLVideoElement) {
    if (!video || !video.duration) return;
    const target = event.currentTarget as HTMLElement;
    const rect = target.getBoundingClientRect();
    const pos = (event.clientX - rect.left) / rect.width;
    video.currentTime = pos * video.duration;
    this.videoProgress.set(pos * 100);
  }

  toggleVideoFullscreen(video: HTMLVideoElement) {
    if (!video) return;
    if (!document.fullscreenElement) {
      video.requestFullscreen?.().catch(() => {});
    } else {
      document.exitFullscreen?.().catch(() => {});
    }
  }
}
