import { Component, inject, OnInit } from '@angular/core';
import { CommonModule } from '@angular/common';
import { RouterModule } from '@angular/router';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { SettingService } from '../../services/setting.service';
import { ProductService } from '../../services/product.service';
import { AuthService } from '../../services/auth.service';
import { EventTemplate, NotificationService } from '../../services/notification.service';
import { DEFAULT_GST_STATE_CODE, GST_STATE_CODES, GSTIN_PATTERN, PAN_PATTERN } from '../../core/gst-state-codes';

/** Default series prefix for web invoices: WEB/2026-27/000001. */
const DEFAULT_INVOICE_SERIES_PREFIX = 'WEB';
const DEFAULT_SERVICE_INVOICE_SERIES_PREFIX = 'SRV';
const DEFAULT_REPAIR_SERVICE_SAC = '998722';

/**
 * Home-page keys from the API contract (section 1). Every one of these is a
 * string in the flat settings map; empty string means "use the storefront
 * default". They are listed once here so the form, the load and the save all
 * agree on the key set.
 */
const HOME_TEXT_KEYS = [
  'home.heroEyebrow',
  'home.heroTitle',
  'home.heroSubtitle',
  'home.heroImageUrl',
  'home.heroImageAlt',
  'home.heroCaptionLabel',
  'home.heroCaptionTitle',
  'home.heroPrimaryCtaLabel',
  'home.heroPrimaryCtaLink',
  'home.heroSecondaryCtaLabel',
  'home.heroSecondaryCtaLink',
  'home.featuredEyebrow',
  'home.featuredTitle',
] as const;

const HOME_PREFIX = 'home.';

@Component({
  selector: 'app-settings',
  standalone: true,
  imports: [CommonModule, ReactiveFormsModule, RouterModule],
  templateUrl: './settings.component.html'
})
export class SettingsComponent implements OnInit {
  private fb = inject(FormBuilder);
  private settingService = inject(SettingService);
  private productService = inject(ProductService);
  private authService = inject(AuthService);

  /** Shown in place of the old hardcoded profile card. */
  readonly adminEmail = this.authService.currentUserEmail();

  /** Only settings.write may save; everyone with settings.read may look. */
  get canWrite(): boolean {
    return this.authService.can('settings.write');
  }

  settingsForm = this.fb.group({
    companyAddress: ['', Validators.required],
    companyPhone: ['', Validators.required],
    companyEmail: ['', [Validators.required, Validators.email]],
    whatsappNumber: ['', Validators.required],
    companyInstagram: [''],
    companyFacebook: [''],
    usdRate: ['0.012', Validators.required],
    eurRate: ['0.011', Validators.required],
    gbpRate: ['0.009', Validators.required],
    // Rates are stored as decimal fractions (0.03 = 3%). The only rule was
    // `required` on a type="text" input, so an operator reading the label as a
    // percentage and typing 3 set a 300% tax rate across the whole catalogue,
    // with no confirmation and no audit entry. Bounded to 0..1 -- a rate above
    // 100% is never valid.
    taxRateJewelry: ['0.03', [Validators.required, Validators.min(0), Validators.max(1)]],
    taxRateGemstones: ['0.0025', [Validators.required, Validators.min(0), Validators.max(1)]],
    taxRateDefault: ['0.03', [Validators.required, Validators.min(0), Validators.max(1)]],
    // Tax invoice (GST contract). The legal name, GSTIN and PAN print on every
    // invoice; the state code decides CGST+SGST vs IGST and must match the
    // GSTIN's first two digits; the prefix starts the invoice series.
    companyLegalName: [''],
    companyGstin: ['', [Validators.pattern(GSTIN_PATTERN)]],
    companyPan: ['', [Validators.pattern(PAN_PATTERN)]],
    companyStateCode: [DEFAULT_GST_STATE_CODE, [Validators.required, Validators.pattern(/^\d{2}$/)]],
    invoiceSeriesPrefix: [DEFAULT_INVOICE_SERIES_PREFIX, [Validators.required, Validators.pattern(/^[A-Z0-9-]{1,10}$/)]],
    // Repairs & services: whole-rupee "from" prices shown on the storefront
    // /repairs catalogue. Empty means "Quote on assessment".
    repairPriceResize: ['', [Validators.pattern(/^\d{0,9}$/)]],
    repairPricePolish: ['', [Validators.pattern(/^\d{0,9}$/)]],
    repairPriceStoneReset: ['', [Validators.pattern(/^\d{0,9}$/)]],
    repairPriceRhodium: ['', [Validators.pattern(/^\d{0,9}$/)]],
    repairPriceChainRepair: ['', [Validators.pattern(/^\d{0,9}$/)]],
    repairPriceEngraving: ['', [Validators.pattern(/^\d{0,9}$/)]],
    repairPriceCleaning: ['', [Validators.pattern(/^\d{0,9}$/)]],
    repairPriceOther: ['', [Validators.pattern(/^\d{0,9}$/)]],
    // Service tax invoice for repair jobs: own number series, SAC and the
    // GST rate applied to the (tax-inclusive) estimate or final bill.
    serviceInvoiceSeriesPrefix: [DEFAULT_SERVICE_INVOICE_SERIES_PREFIX, [Validators.required, Validators.pattern(/^[A-Z0-9-]{1,10}$/)]],
    repairServiceSac: [DEFAULT_REPAIR_SERVICE_SAC, [Validators.required, Validators.pattern(/^\d{4,8}$/)]],
    taxRateRepairService: ['0.18', [Validators.required, Validators.min(0), Validators.max(1)]],
    // Old gold exchange quotes on /exchange: deduction off the fine-metal value
    // and the silver rate (silver has no live feed).
    oldGoldDeductionPct: ['2', [Validators.min(0), Validators.max(50)]],
    silverRatePerGram: ['', [Validators.pattern(/^\d{0,7}(\.\d{0,2})?$/)]],
    // Rewards (LoyaltyService on the API reads these with the same defaults).
    loyaltyPointsPer100: ['1', [Validators.required, Validators.min(0), Validators.pattern(/^\d{1,4}$/)]],
    loyaltyPointValue: ['0.25', [Validators.required, Validators.min(0.01), Validators.pattern(/^\d{0,4}(\.\d{0,2})?$/)]],
    loyaltyMaxRedeemPct: ['10', [Validators.required, Validators.min(0), Validators.max(100)]],
    loyaltyExpiryMonths: ['12', [Validators.required, Validators.min(1), Validators.pattern(/^\d{1,3}$/)]],
    loyaltyReferralBonus: ['200', [Validators.required, Validators.min(0), Validators.pattern(/^\d{1,6}$/)]],
    // Appointments (AppointmentService slot rules) and returns (ReturnService window).
    appointmentSlotMinutes: ['60', [Validators.required, Validators.min(5), Validators.max(1440), Validators.pattern(/^\d{1,4}$/)]],
    appointmentOpenHour: ['11', [Validators.required, Validators.min(0), Validators.max(23), Validators.pattern(/^\d{1,2}$/)]],
    appointmentCloseHour: ['19', [Validators.required, Validators.min(1), Validators.max(24), Validators.pattern(/^\d{1,2}$/)]],
    appointmentMaxPerSlot: ['2', [Validators.required, Validators.min(1), Validators.pattern(/^\d{1,3}$/)]],
    appointmentLeadHours: ['4', [Validators.required, Validators.min(0), Validators.pattern(/^\d{1,3}$/)]],
    returnWindowDays: ['7', [Validators.required, Validators.min(0), Validators.pattern(/^\d{1,3}$/)]],
    // Policy pages on the storefront (/returns, /shipping, /cancellation, /privacy).
    // Empty means the page says the terms are not published yet.
    returnPolicyText: [''],
    shippingPolicyText: [''],
    cancellationPolicyText: [''],
    warrantyPolicyText: [''],
    warrantyLabel: ['', [Validators.maxLength(60)]],
    grievanceOfficerName: [''],
    grievanceOfficerEmail: ['', [Validators.email]],
    grievanceOfficerPhone: [''],
    // Social queue (SocialPostService.autoPublish): stored as the text "true" or
    // "false"; anything but "true" is off. A checkbox here, so the load and the
    // save convert it (see ngOnInit and onSubmit).
    socialAutoPublish: [false],
  });

  /** Storefront service catalogue order; label shown next to each "from" price field. */
  readonly repairPriceFields: Array<{ control: string; label: string }> = [
    { control: 'repairPriceResize', label: 'Resizing' },
    { control: 'repairPricePolish', label: 'Polishing' },
    { control: 'repairPriceStoneReset', label: 'Stone resetting' },
    { control: 'repairPriceRhodium', label: 'Rhodium plating' },
    { control: 'repairPriceChainRepair', label: 'Chain repair' },
    { control: 'repairPriceEngraving', label: 'Engraving' },
    { control: 'repairPriceCleaning', label: 'Professional cleaning' },
    { control: 'repairPriceOther', label: 'Something else' },
  ];

  /** Long policy texts, in the order the storefront shows them. */
  readonly policyFields: Array<{ control: string; label: string; hint: string }> = [
    { control: 'returnPolicyText', label: 'Returns and refunds', hint: 'What can be returned, in what condition, who pays the courier, and how and when the money goes back.' },
    { control: 'shippingPolicyText', label: 'Shipping', hint: 'Where you deliver, how long it takes, what it costs, and whether parcels are insured.' },
    { control: 'cancellationPolicyText', label: 'Cancellations', hint: 'Until when an order can be cancelled, and that a made-to-order piece cannot be.' },
    { control: 'warrantyPolicyText', label: 'Warranty (optional)', hint: 'Leave empty if you give none; the page then has no warranty section.' },
  ];

  readonly gstStateCodes = GST_STATE_CODES;

  fieldInvalid(control: string): boolean {
    const c = this.settingsForm.get(control);
    return !!c && c.invalid && (c.dirty || c.touched);
  }

  /** The GSTIN's first two digits are its state; flag a mismatch with the chosen state code. */
  gstinStateMismatch(): boolean {
    const gstin = String(this.settingsForm.get('companyGstin')?.value ?? '');
    const state = String(this.settingsForm.get('companyStateCode')?.value ?? '');
    return gstin.length === 15 && !!state && gstin.slice(0, 2) !== state;
  }

  /** Identifiers are stored the way they print: upper case, no spaces. */
  normaliseTaxField(control: 'companyGstin' | 'companyPan' | 'invoiceSeriesPrefix' | 'serviceInvoiceSeriesPrefix') {
    const c = this.settingsForm.get(control);
    if (!c) return;
    const next = String(c.value ?? '').toUpperCase().replace(/\s+/g, '');
    if (next !== c.value) c.setValue(next);
  }

  /**
   * Home-page card. Kept as a separate group because the keys contain dots,
   * which reactive forms cannot use as control names; toHomeMap() converts
   * back to the flat home.* keys on save.
   */
  /**
   * Messaging: per-event WhatsApp template name and SMS text overrides,
   * stored as global_settings keys wa.template.<EVENT> / sms.template.<EVENT>
   * (empty = built-in default, "off" = channel disabled for that event).
   * Loaded from /admin/notifications/events; saved with the rest of the form.
   */
  private notificationService = inject(NotificationService);
  messagingEvents: EventTemplate[] = [];
  waOverrides: Record<string, string> = {};
  smsOverrides: Record<string, string> = {};
  messagingDirty = false;

  private loadMessaging(settings: Record<string, string>) {
    this.notificationService.events().subscribe({
      next: (events) => {
        this.messagingEvents = events.filter(e => e.event !== 'OTP');
        for (const e of events) {
          this.waOverrides[e.event] = settings['wa.template.' + e.event] ?? '';
          this.smsOverrides[e.event] = settings['sms.template.' + e.event] ?? '';
        }
      },
      error: () => { /* section stays empty; the rest of the page still works */ },
    });
  }

  setWaOverride(event: string, value: string) {
    this.waOverrides[event] = value;
    this.messagingDirty = true;
  }

  setSmsOverride(event: string, value: string) {
    this.smsOverrides[event] = value;
    this.messagingDirty = true;
  }

  /** Flat wa.template.* / sms.template.* map for the PUT body; empty strings clear an override. */
  private toMessagingMap(): Record<string, string> {
    const out: Record<string, string> = {};
    for (const e of this.messagingEvents) {
      out['wa.template.' + e.event] = (this.waOverrides[e.event] ?? '').trim();
      out['sms.template.' + e.event] = (this.smsOverrides[e.event] ?? '').trim();
    }
    return out;
  }

  homeForm = this.fb.group({
    heroEyebrow: [''],
    heroTitle: [''],
    heroSubtitle: [''],
    heroImageUrl: [''],
    heroImageAlt: [''],
    heroCaptionLabel: [''],
    heroCaptionTitle: [''],
    heroPrimaryCtaLabel: [''],
    heroPrimaryCtaLink: [''],
    heroSecondaryCtaLabel: [''],
    heroSecondaryCtaLink: [''],
    trustBadge1: [''],
    trustBadge2: [''],
    trustBadge3: [''],
    simulatorEnabled: [true],
    // Number input; null means "not set" and is saved as an empty string.
    simulatorBasePrice: [null as number | null, [Validators.min(0)]],
    featuredEyebrow: [''],
    featuredTitle: [''],
  });

  /** A rate as a readable percentage, so the operator can sanity-check it. */
  ratePercent(control: string): string {
    const raw = this.settingsForm.get(control)?.value;
    const n = parseFloat(raw);
    if (!Number.isFinite(n)) return '';
    return `${(n * 100).toFixed(2)}%`;
  }

  rateInvalid(control: string): boolean {
    const c = this.settingsForm.get(control);
    return !!c && c.invalid && (c.dirty || c.touched);
  }

  saving = false;
  successMessage = '';
  errorMessage = '';

  uploadingHero = false;
  heroUploadError = '';

  get heroImageUrl(): string {
    return this.homeForm.get('heroImageUrl')?.value || '';
  }

  ngOnInit() {
    this.settingService.getSettings().subscribe({
      next: (settings) => {
        if (settings) {
          this.settingsForm.patchValue(settings);
          // The stored value is text; a checkbox would read the text "false" as ticked.
          this.settingsForm.patchValue({
            socialAutoPublish: String(settings['socialAutoPublish'] ?? '').trim().toLowerCase() === 'true',
          });
          this.patchHome(settings);
          this.loadMessaging(settings);
          // Keys the API has not stored yet come back missing or empty; keep the defaults.
          if (!String(this.settingsForm.get('companyStateCode')?.value ?? '').trim()) {
            this.settingsForm.patchValue({ companyStateCode: DEFAULT_GST_STATE_CODE });
          }
          if (!String(this.settingsForm.get('invoiceSeriesPrefix')?.value ?? '').trim()) {
            this.settingsForm.patchValue({ invoiceSeriesPrefix: DEFAULT_INVOICE_SERIES_PREFIX });
          }
          if (!String(this.settingsForm.get('serviceInvoiceSeriesPrefix')?.value ?? '').trim()) {
            this.settingsForm.patchValue({ serviceInvoiceSeriesPrefix: DEFAULT_SERVICE_INVOICE_SERIES_PREFIX });
          }
          if (!String(this.settingsForm.get('repairServiceSac')?.value ?? '').trim()) {
            this.settingsForm.patchValue({ repairServiceSac: DEFAULT_REPAIR_SERVICE_SAC });
          }
          if (!String(this.settingsForm.get('taxRateRepairService')?.value ?? '').trim()) {
            this.settingsForm.patchValue({ taxRateRepairService: '0.18' });
          }
          this.normaliseTaxField('serviceInvoiceSeriesPrefix');
          this.normaliseTaxField('companyGstin');
          this.normaliseTaxField('companyPan');
          this.normaliseTaxField('invoiceSeriesPrefix');
        }
      },
      error: (err) => console.error('Error loading settings', err)
    });
  }

  private patchHome(settings: Record<string, string>) {
    const patch: Record<string, unknown> = {};
    for (const key of HOME_TEXT_KEYS) {
      patch[key.slice(HOME_PREFIX.length)] = settings[key] ?? '';
    }

    const badges = (settings['home.trustBadges'] ?? '').split('|').map(b => b.trim());
    patch['trustBadge1'] = badges[0] ?? '';
    patch['trustBadge2'] = badges[1] ?? '';
    patch['trustBadge3'] = badges[2] ?? '';

    // Default is "true" when unset, matching the storefront default.
    const enabled = settings['home.simulatorEnabled'];
    patch['simulatorEnabled'] = enabled === undefined || enabled === '' ? true : enabled === 'true';

    const price = parseFloat(settings['home.simulatorBasePrice'] ?? '');
    patch['simulatorBasePrice'] = Number.isFinite(price) ? price : null;

    this.homeForm.patchValue(patch);
  }

  /** Flat home.* map for the PUT body. Empty strings are intentional. */
  private toHomeMap(): Record<string, string> {
    const v = this.homeForm.getRawValue() as Record<string, unknown>;
    const out: Record<string, string> = {};
    for (const key of HOME_TEXT_KEYS) {
      const raw = v[key.slice(HOME_PREFIX.length)];
      out[key] = raw === null || raw === undefined ? '' : String(raw).trim();
    }

    out['home.trustBadges'] = [v['trustBadge1'], v['trustBadge2'], v['trustBadge3']]
      .map(b => (typeof b === 'string' ? b.trim() : ''))
      .filter(b => b.length > 0)
      .join('|');

    out['home.simulatorEnabled'] = v['simulatorEnabled'] ? 'true' : 'false';

    const price = v['simulatorBasePrice'];
    out['home.simulatorBasePrice'] =
      typeof price === 'number' && Number.isFinite(price) ? String(price) : '';

    return out;
  }

  /**
   * The storefront shows "N-day returns" from returnPolicyDays. It is written here from the
   * return window the shop really applies, and only once a returns policy is published, so the
   * promise and the rule cannot differ.
   */
  private toPolicyMap(): Record<string, string> {
    const v = this.settingsForm.getRawValue();
    const published = !!String(v.returnPolicyText ?? '').trim();
    const days = Number(v.returnWindowDays);
    return { returnPolicyDays: published && days > 0 ? String(days) : '' };
  }

  onHeroFileChange(event: Event) {
    const input = event.target as HTMLInputElement;
    const file = input.files?.[0];
    if (!file) return;

    this.uploadingHero = true;
    this.heroUploadError = '';
    this.productService.uploadImage(file).subscribe({
      next: (res: { url?: string }) => {
        if (res?.url) {
          this.homeForm.patchValue({ heroImageUrl: res.url });
          this.homeForm.markAsDirty();
        } else {
          this.heroUploadError = 'Upload succeeded but no URL was returned.';
        }
        this.uploadingHero = false;
        input.value = '';
      },
      error: (err) => {
        console.error('Hero image upload failed', err);
        this.heroUploadError = 'Failed to upload the hero image.';
        this.uploadingHero = false;
        input.value = '';
      }
    });
  }

  clearHeroImage() {
    this.homeForm.patchValue({ heroImageUrl: '' });
    this.homeForm.markAsDirty();
  }

  onSubmit() {
    this.normaliseTaxField('companyGstin');
    this.normaliseTaxField('companyPan');
    this.normaliseTaxField('invoiceSeriesPrefix');
    if (this.settingsForm.invalid || this.homeForm.invalid || this.uploadingHero) {
      this.settingsForm.markAllAsTouched();
      this.homeForm.markAllAsTouched();
      return;
    }

    this.saving = true;
    this.successMessage = '';
    this.errorMessage = '';

    const payload = {
      ...this.settingsForm.value,
      socialAutoPublish: this.settingsForm.value.socialAutoPublish === true ? 'true' : 'false',
      ...this.toPolicyMap(),
      ...this.toHomeMap(),
      ...this.toMessagingMap(),
    };

    this.settingService.updateSettings(payload).subscribe({
      next: () => {
        this.saving = false;
        this.successMessage = 'Settings saved successfully!';
        setTimeout(() => this.successMessage = '', 3000);
      },
      error: (err) => {
        console.error('Failed to save settings', err);
        this.errorMessage = 'Failed to save settings.';
        this.saving = false;
      }
    });
  }
}
