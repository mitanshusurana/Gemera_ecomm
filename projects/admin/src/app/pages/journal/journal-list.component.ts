import { Component, inject, OnInit } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { environment } from '../../../environments/environment';
import { JournalGuide, JournalGuideRequest, JournalService } from '../../services/journal.service';

/** Lower-case letters and digits in groups joined by single hyphens; the API checks the same. */
const SLUG_PATTERN = /^[a-z0-9]+(-[a-z0-9]+)*$/;

/** The Journal's buying guides: list, write, publish and delete. Gated by products.write. */
@Component({
  selector: 'app-journal-list',
  standalone: true,
  imports: [CommonModule, ReactiveFormsModule],
  templateUrl: './journal-list.component.html'
})
export class JournalListComponent implements OnInit {
  private fb = inject(FormBuilder);
  private journalService = inject(JournalService);

  private readonly storefrontUrl = environment.storefrontUrl.replace(/\/+$/, '');

  guides: JournalGuide[] = [];
  loading = true;
  error = '';

  // Create / edit form (inline, like the coupon form)
  formOpen = false;
  /** Guide being edited, or null when creating. */
  editing: JournalGuide | null = null;
  saving = false;
  formError = '';
  savedMessage = '';

  // Delete action (inline confirm)
  confirmDeleteId: string | null = null;
  deleting = false;

  guideForm = this.fb.nonNullable.group({
    title: ['', [Validators.required, Validators.maxLength(200)]],
    slug: ['', [Validators.required, Validators.maxLength(120), Validators.pattern(SLUG_PATTERN)]],
    topic: ['', [Validators.maxLength(60)]],
    readingMinutes: [null as number | null, [Validators.min(1), Validators.max(120), Validators.pattern(/^\d+$/)]],
    summary: ['', [Validators.maxLength(500)]],
    body: ['', [Validators.required]],
    published: [false],
  });

  ngOnInit() {
    this.loadGuides();
  }

  loadGuides() {
    this.loading = true;
    this.error = '';
    this.journalService.getGuides().subscribe({
      next: (guides) => {
        this.guides = guides;
        this.loading = false;
      },
      error: (err) => {
        console.error('Failed to load journal guides', err);
        this.error = 'Failed to load the guides.';
        this.loading = false;
      }
    });
  }

  // -------------------------------------------------------------------
  // Display helpers
  // -------------------------------------------------------------------

  invalid(control: string): boolean {
    const c = this.guideForm.get(control);
    return !!c && c.invalid && (c.dirty || c.touched);
  }

  /** Where a guide is (or will be) read on the storefront. */
  storefrontLink(slug: string): string {
    return `${this.storefrontUrl}/journal/${encodeURIComponent(slug)}`;
  }

  /** What the storefront will make of the body as typed: headings, paragraphs and words. */
  get bodyStats(): { headings: number; paragraphs: number; words: number } {
    const blocks = this.guideForm.controls.body.value
      .replace(/\r\n?/g, '\n')
      .split('\n')
      .map(line => line.trim());
    let headings = 0;
    let paragraphs = 0;
    let words = 0;
    let inParagraph = false;
    for (const line of blocks) {
      if (line.startsWith('## ')) {
        headings++;
        inParagraph = false;
        words += line.slice(3).split(/\s+/).filter(Boolean).length;
      } else if (line === '') {
        inParagraph = false;
      } else {
        if (!inParagraph) paragraphs++;
        inParagraph = true;
        words += line.split(/\s+/).filter(Boolean).length;
      }
    }
    return { headings, paragraphs, words };
  }

  /** Slugs are lower case with hyphens between words: "How to judge a spinel" becomes "how-to-judge-a-spinel". */
  private slugify(text: string): string {
    return text
      .toLowerCase()
      .replace(/[^a-z0-9]+/g, '-')
      .replace(/^-+|-+$/g, '')
      .slice(0, 120)
      .replace(/-+$/g, '');
  }

  /** Tidy what was typed into the slug box when the cursor leaves it. */
  normaliseSlug() {
    const c = this.guideForm.controls.slug;
    const next = this.slugify(c.value);
    if (next !== c.value) c.setValue(next);
  }

  /** A new guide takes its slug from the title until staff type a slug of their own. */
  suggestSlug() {
    if (this.editing) return;
    const slug = this.guideForm.controls.slug;
    if (slug.dirty && slug.value) return;
    slug.setValue(this.slugify(this.guideForm.controls.title.value));
  }

  // -------------------------------------------------------------------
  // Create / edit
  // -------------------------------------------------------------------

  openCreate() {
    this.editing = null;
    this.formError = '';
    this.savedMessage = '';
    this.confirmDeleteId = null;
    this.guideForm.reset({
      title: '',
      slug: '',
      topic: '',
      readingMinutes: null,
      summary: '',
      body: '',
      published: false,
    });
    this.formOpen = true;
  }

  openEdit(guide: JournalGuide) {
    this.editing = guide;
    this.formError = '';
    this.savedMessage = '';
    this.confirmDeleteId = null;
    this.guideForm.reset({
      title: guide.title ?? '',
      slug: guide.slug ?? '',
      topic: guide.topic ?? '',
      readingMinutes: guide.readingMinutes ?? null,
      summary: guide.summary ?? '',
      body: guide.body ?? '',
      published: guide.published === true,
    });
    this.formOpen = true;
  }

  closeForm() {
    this.formOpen = false;
    this.editing = null;
    this.formError = '';
  }

  submit() {
    this.normaliseSlug();
    if (this.guideForm.invalid) {
      this.guideForm.markAllAsTouched();
      return;
    }
    const v = this.guideForm.getRawValue();
    if (!v.body.trim()) {
      this.formError = 'The guide needs a body.';
      return;
    }

    const minutes = v.readingMinutes == null || v.readingMinutes === ('' as unknown) ? null : Math.round(Number(v.readingMinutes));
    const body: JournalGuideRequest = {
      slug: v.slug.trim(),
      title: v.title.trim(),
      summary: v.summary.trim(),
      topic: v.topic.trim(),
      readingMinutes: minutes,
      body: v.body,
      published: !!v.published,
    };

    this.saving = true;
    this.formError = '';
    const request = this.editing
      ? this.journalService.updateGuide(this.editing.id, body)
      : this.journalService.createGuide(body);
    const wasEditing = !!this.editing;

    request.subscribe({
      next: (saved) => {
        this.saving = false;
        const title = saved?.title || body.title;
        const state = (saved?.published ?? body.published) ? 'published' : 'saved as a draft';
        this.savedMessage = wasEditing ? `"${title}" updated and ${state}.` : `"${title}" created and ${state}.`;
        this.closeForm();
        this.loadGuides();
      },
      error: (err) => {
        console.error('Failed to save journal guide', err);
        this.formError = err?.error?.message || err?.error?.detail || 'Failed to save the guide.';
        this.saving = false;
      }
    });
  }

  // -------------------------------------------------------------------
  // Delete
  // -------------------------------------------------------------------

  askDelete(guide: JournalGuide) {
    this.confirmDeleteId = guide.id;
  }

  cancelDelete() {
    this.confirmDeleteId = null;
  }

  confirmDelete(guide: JournalGuide) {
    this.deleting = true;
    this.error = '';
    this.journalService.deleteGuide(guide.id).subscribe({
      next: () => {
        this.deleting = false;
        this.confirmDeleteId = null;
        this.guides = this.guides.filter(g => g.id !== guide.id);
        if (this.editing?.id === guide.id) this.closeForm();
        this.savedMessage = `"${guide.title}" deleted.`;
      },
      error: (err) => {
        console.error('Failed to delete journal guide', err);
        this.error = err?.error?.message || 'Failed to delete the guide.';
        this.deleting = false;
        this.confirmDeleteId = null;
      }
    });
  }
}
