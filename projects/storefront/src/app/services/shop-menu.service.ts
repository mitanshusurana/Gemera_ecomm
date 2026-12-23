import { Injectable, computed, inject, signal } from '@angular/core';
import { ProductService } from './product.service';
import { CategoryLabelService } from './category-label.service';

export interface ShopLink {
  /** Category slug for `/products?category=`. */
  slug: string;
  /** "Yellow Sapphire (Pukhraj)" */
  label: string;
  /** "Yellow Sapphire", for the narrow header bar. */
  short: string;
}

/** Parent groups; the pieces in them are listed under their own kind of stone. */
const TOO_GENERAL = new Set(['loose-gemstones', 'precious', 'semi-precious']);

/** What most shoppers come for first; anything else follows in alphabetical order. */
const FIRST = ['yellow-sapphire', 'emerald', 'ruby', 'blue-sapphire'];

function rank(slug: string): number {
  const i = FIRST.findIndex((name) => slug.toLowerCase().includes(name));
  return i < 0 ? FIRST.length : i;
}

/**
 * The shop links in the header, the footer and on the home page. They are the
 * categories that have something published in them, so the menu never leads to an
 * empty page: it used to offer rings, necklaces, earrings and diamonds while the
 * shop sold only loose stones. A category joins the menu when its first piece is
 * published.
 */
@Injectable({ providedIn: 'root' })
export class ShopMenuService {
  private labels = inject(CategoryLabelService);
  private slugs = signal<string[]>([]);

  readonly links = computed<ShopLink[]>(() =>
    this.slugs()
      .filter((slug) => !TOO_GENERAL.has(slug.toLowerCase()))
      .map((slug) => {
        const label = this.labels.label(slug);
        return { slug, label, short: label.replace(/\s*\(.*\)\s*$/, '') || label };
      })
      .sort((a, b) => rank(a.slug) - rank(b.slug) || a.label.localeCompare(b.label)),
  );

  constructor() {
    inject(ProductService).getFacets().subscribe({
      next: (facets) => this.slugs.set(facets?.categories ?? []),
      error: () => {
        // No links rather than wrong ones; "All" still leads to the full list.
      },
    });
  }
}
