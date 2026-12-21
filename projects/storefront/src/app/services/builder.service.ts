import { Injectable, computed, signal } from '@angular/core';
import { Product } from '../core/models';

export type JewelryCategoryType = 'rings' | 'pendants' | 'necklaces' | 'earrings' | 'bracelets';

/** 1 type, 2 stone, 3 design choices, 4 review and quote request. */
export type BuilderStep = 1 | 2 | 3 | 4;

export interface SettingStyleOption {
  name: string;
  /** What the style is, in one line. Styles carry no price: the workshop quotes them. */
  note: string;
}

export interface JewelryCategoryOption {
  id: JewelryCategoryType;
  name: string;
  subtitle: string;
  icon: string;
  styles: SettingStyleOption[];
  sizingLabel: string;
  sizingOptions: string[];
}

export interface MetalOption {
  id: string;
  name: string;
  colorCode: string;
}

/** Offered for style and size, so nobody has to guess to get a quote. */
export const UNDECIDED = 'Not sure yet, please advise';

const UNDECIDED_STYLE: SettingStyleOption = {
  name: UNDECIDED,
  note: 'The workshop suggests a setting for this stone.',
};

const SOLITAIRE: SettingStyleOption = { name: 'Solitaire', note: 'The stone on its own, held by claws.' };
const HALO: SettingStyleOption = { name: 'Halo', note: 'A border of small stones around the centre stone.' };
const BEZEL: SettingStyleOption = { name: 'Bezel', note: 'A rim of metal all the way round the stone.' };
const THREE_STONE: SettingStyleOption = { name: 'Three-stone', note: 'The centre stone with a smaller stone on each side.' };

/**
 * The jewellery builder's selections and its static option lists.
 *
 * The shop makes jewellery to order: the customer picks a stone from stock and
 * the workshop quotes the setting, metal and making. So the only priced item
 * here is the stone; styles, metals and sizes are choices passed on with the
 * quote request and carry no price of their own.
 */
@Injectable({
  providedIn: 'root'
})
export class BuilderService {
  currentStep = signal<BuilderStep>(1);

  selectedCategory = signal<JewelryCategoryType | null>(null);
  selectedStone = signal<Product | null>(null);
  selectedStyle = signal<string | null>(null);
  selectedMetal = signal<string>('18k-yellow');
  selectedSizeOrLength = signal<string>(UNDECIDED);
  customEngraving = signal<string>('');

  readonly categoryOptions: JewelryCategoryOption[] = [
    {
      id: 'rings',
      name: 'Ring',
      subtitle: 'Your stone set as a ring, in the style and size you choose.',
      icon: '💍',
      styles: [SOLITAIRE, HALO, BEZEL, THREE_STONE, UNDECIDED_STYLE],
      sizingLabel: 'Ring size (US)',
      sizingOptions: [UNDECIDED, 'Size 5 (US)', 'Size 6 (US)', 'Size 7 (US)', 'Size 8 (US)', 'Size 9 (US)', 'Size 10 (US)'],
    },
    {
      id: 'pendants',
      name: 'Pendant',
      subtitle: 'Your stone set as a pendant, on a chain of the length you choose.',
      icon: '✨',
      styles: [SOLITAIRE, HALO, BEZEL, UNDECIDED_STYLE],
      sizingLabel: 'Chain length',
      sizingOptions: [UNDECIDED, '16 Inches (Choker Style)', '18 Inches (Standard Princess)', '20 Inches (Matinee)', '22 Inches (Opera)'],
    },
    {
      id: 'necklaces',
      name: 'Necklace',
      subtitle: 'Your stone as the centre of a necklace.',
      icon: '📿',
      styles: [SOLITAIRE, HALO, BEZEL, UNDECIDED_STYLE],
      sizingLabel: 'Necklace length',
      sizingOptions: [UNDECIDED, '16 Inches (Choker Style)', '18 Inches (Standard Princess)', '20 Inches (Matinee)', '22 Inches (Opera)'],
    },
    {
      id: 'earrings',
      name: 'Earrings',
      subtitle: 'Earrings need a pair. Choose one stone here and ask us about a second to match it.',
      icon: '💎',
      styles: [
        { name: 'Stud', note: 'The stone sits on the ear lobe, held by claws.' },
        { name: 'Halo stud', note: 'A stud with a border of small stones.' },
        { name: 'Bezel stud', note: 'A stud with a rim of metal round the stone.' },
        { name: 'Drop', note: 'The stone hangs below the ear lobe.' },
        UNDECIDED_STYLE,
      ],
      sizingLabel: 'Earring backing',
      sizingOptions: [UNDECIDED, 'Secure Screw Back', 'Comfort Push Back', 'La Pousette Lock'],
    },
    {
      id: 'bracelets',
      name: 'Bracelet or bangle',
      subtitle: 'Your stone set into a bracelet or a bangle.',
      icon: '👑',
      styles: [SOLITAIRE, HALO, BEZEL, UNDECIDED_STYLE],
      sizingLabel: 'Wrist size',
      sizingOptions: [UNDECIDED, '6.5 Inches (Petite)', '7.0 Inches (Standard)', '7.5 Inches (Medium)', '8.0 Inches (Large)'],
    },
  ];

  readonly metalOptions: MetalOption[] = [
    { id: '18k-yellow', name: '18K Yellow Gold', colorCode: '#D4AF37' },
    { id: '18k-rose', name: '18K Rose Gold', colorCode: '#B76E79' },
    { id: '18k-white', name: '18K White Gold', colorCode: '#E5E4E2' },
    { id: 'platinum', name: 'Platinum 950', colorCode: '#C0C0C0' },
  ];

  /** The chosen jewellery type with its style and size lists; null until step 1 is done. */
  readonly categoryOption = computed(
    () => this.categoryOptions.find((c) => c.id === this.selectedCategory()) ?? null,
  );

  readonly selectedMetalName = computed(
    () => this.metalOptions.find((m) => m.id === this.selectedMetal())?.name ?? this.metalOptions[0].name,
  );

  /** Step 1. Style and size lists differ by type, so a choice that no longer applies is dropped. */
  setCategory(category: JewelryCategoryType) {
    this.selectedCategory.set(category);
    const option = this.categoryOption();
    if (!option?.styles.some((s) => s.name === this.selectedStyle())) {
      this.selectedStyle.set(null);
    }
    if (!option?.sizingOptions.includes(this.selectedSizeOrLength())) {
      this.selectedSizeOrLength.set(UNDECIDED);
    }
    this.currentStep.set(2);
  }

  /** Step 2. */
  setStone(product: Product) {
    this.selectedStone.set(product);
    this.currentStep.set(3);
  }

  /** The chosen stone is no longer on offer: back to the stone list. */
  clearStone() {
    this.selectedStone.set(null);
    if (this.currentStep() > 2) {
      this.currentStep.set(this.selectedCategory() ? 2 : 1);
    }
  }

  canGoToStep(step: BuilderStep): boolean {
    if (step === 1) return true;
    if (!this.selectedCategory()) return false;
    if (step === 2) return true;
    if (!this.selectedStone()) return false;
    if (step === 3) return true;
    return !!this.selectedStyle();
  }

  goToStep(step: BuilderStep) {
    if (this.canGoToStep(step)) {
      this.currentStep.set(step);
    }
  }

  /** Start a new design after a quote request has been sent. */
  reset() {
    this.selectedCategory.set(null);
    this.selectedStone.set(null);
    this.selectedStyle.set(null);
    this.selectedMetal.set(this.metalOptions[0].id);
    this.selectedSizeOrLength.set(UNDECIDED);
    this.customEngraving.set('');
    this.currentStep.set(1);
  }
}
