import { Component, OnInit, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { ToastrService } from 'ngx-toastr';
import { AdminReview, ReviewService, ReviewStatus } from '../../services/review.service';

type ReviewFilter = ReviewStatus | 'ALL';

/**
 * Review moderation. A customer's review is PENDING until someone here approves it;
 * only approved reviews show on the product page.
 */
@Component({
  selector: 'app-review-list',
  standalone: true,
  imports: [CommonModule, FormsModule],
  template: `
    <div class="px-4 sm:px-6 lg:px-8 pb-12">
      <div class="py-6">
        <h1 class="text-xl font-semibold text-ink">Reviews</h1>
        <p class="mt-2 text-sm text-ink/70">A new review waits here. It shows on the product page only after it is approved.</p>
      </div>

      <div class="mb-4 flex flex-wrap gap-2" role="group" aria-label="Filter reviews by status">
        <button *ngFor="let f of filters" type="button" (click)="setFilter(f.value)"
                [attr.aria-pressed]="filter() === f.value"
                class="rounded-full border px-4 py-1.5 text-sm font-medium transition-colors"
                [ngClass]="filter() === f.value ? 'bg-primary text-surface border-primary' : 'bg-surface text-ink border-ink/20 hover:bg-ink/5'">
          {{ f.label }}
        </button>
      </div>

      <div *ngIf="error()" class="mb-4 rounded-lg border border-red-200 bg-red-50 p-4 text-sm text-red-800">{{ error() }}</div>

      <div class="overflow-x-auto shadow ring-1 ring-black ring-opacity-5 md:rounded-lg bg-surface">
        <table class="min-w-full divide-y divide-gray-300">
          <thead class="bg-surface">
            <tr>
              <th scope="col" class="py-3.5 pl-4 pr-3 text-left text-sm font-semibold text-ink sm:pl-6">Product</th>
              <th scope="col" class="px-3 py-3.5 text-left text-sm font-semibold text-ink">Rating</th>
              <th scope="col" class="px-3 py-3.5 text-left text-sm font-semibold text-ink">Comment</th>
              <th scope="col" class="px-3 py-3.5 text-left text-sm font-semibold text-ink">Reviewer</th>
              <th scope="col" class="px-3 py-3.5 text-left text-sm font-semibold text-ink">Date</th>
              <th scope="col" class="px-3 py-3.5 text-left text-sm font-semibold text-ink">Status</th>
              <th scope="col" class="py-3.5 pl-3 pr-4 text-right text-sm font-semibold text-ink sm:pr-6">Actions</th>
            </tr>
          </thead>
          <tbody class="divide-y divide-gray-200">
            <tr *ngFor="let review of reviews()" class="align-top">
              <td class="py-4 pl-4 pr-3 text-sm text-ink sm:pl-6">
                <span class="block font-medium">{{ review.productName || 'Product removed' }}</span>
                <span *ngIf="review.productSku" class="block text-xs font-mono text-ink/70">{{ review.productSku }}</span>
              </td>
              <td class="whitespace-nowrap px-3 py-4 text-sm text-amber-600" [attr.aria-label]="(review.rating || 0) + ' out of 5'">
                {{ stars(review.rating) }}
              </td>
              <td class="px-3 py-4 text-sm text-ink">
                <p class="min-w-[16rem] max-w-md whitespace-pre-line break-words">{{ review.comment || '—' }}</p>
                <p *ngIf="review.moderationNote" class="mt-1 text-xs text-ink/60">Staff note: {{ review.moderationNote }}</p>
              </td>
              <td class="whitespace-nowrap px-3 py-4 text-sm text-ink">{{ review.reviewerName }}</td>
              <td class="whitespace-nowrap px-3 py-4 text-sm text-ink">{{ review.createdAt | date:'mediumDate' }}</td>
              <td class="whitespace-nowrap px-3 py-4 text-sm">
                <span class="inline-flex px-2 py-0.5 rounded-full text-[11px] font-bold uppercase tracking-wide" [ngClass]="statusClass(review.status)">
                  {{ review.status }}
                </span>
              </td>
              <td class="py-4 pl-3 pr-4 text-right text-sm font-medium sm:pr-6">
                <ng-container *ngIf="rejectingId() !== review.id; else rejectForm">
                  <div class="flex justify-end gap-3 whitespace-nowrap">
                    <button *ngIf="review.status !== 'APPROVED'" type="button" (click)="approve(review)" [disabled]="busyId() === review.id"
                            class="text-xs font-medium text-emerald-700 hover:text-emerald-900 disabled:opacity-50">Approve</button>
                    <button *ngIf="review.status !== 'REJECTED'" type="button" (click)="askReject(review)" [disabled]="busyId() === review.id"
                            class="text-xs font-medium text-amber-700 hover:text-amber-900 disabled:opacity-50">Reject</button>
                    <button type="button" (click)="remove(review)" [disabled]="busyId() === review.id"
                            class="text-xs font-medium text-red-600 hover:text-red-900 disabled:opacity-50">Delete</button>
                  </div>
                </ng-container>
                <ng-template #rejectForm>
                  <div class="flex flex-col items-end gap-2">
                    <input type="text" [(ngModel)]="rejectNote" maxlength="255" placeholder="Note for staff (optional)"
                           aria-label="Note for staff (optional)" (keyup.enter)="confirmReject(review)"
                           class="block w-56 rounded-md border-gray-300 shadow-sm focus:border-primary focus:ring-primary text-xs" />
                    <div class="flex gap-2 whitespace-nowrap">
                      <button type="button" (click)="confirmReject(review)" [disabled]="busyId() === review.id"
                              class="text-xs font-bold text-white bg-amber-600 hover:bg-amber-700 rounded px-2 py-1 disabled:opacity-50">
                        {{ busyId() === review.id ? 'Rejecting...' : 'Reject review' }}
                      </button>
                      <button type="button" (click)="cancelReject()" [disabled]="busyId() === review.id"
                              class="text-xs font-medium text-gray-700 hover:text-gray-900">Cancel</button>
                    </div>
                  </div>
                </ng-template>
              </td>
            </tr>
            <tr *ngIf="loading()">
              <td colspan="7" class="px-6 py-6 text-center text-sm text-ink">Loading reviews...</td>
            </tr>
            <tr *ngIf="!loading() && reviews().length === 0">
              <td colspan="7" class="px-6 py-6 text-center text-sm text-ink">{{ emptyText() }}</td>
            </tr>
          </tbody>
        </table>
      </div>

      <div class="mt-4 flex items-center justify-between">
        <p class="text-sm text-ink">
          Page <span class="font-semibold">{{ currentPage() + 1 }}</span> of <span class="font-semibold">{{ totalPages() || 1 }}</span>
          (<span class="font-semibold">{{ totalElements() }}</span> reviews)
        </p>
        <div class="flex gap-2">
          <button type="button" (click)="prevPage()" [disabled]="currentPage() === 0 || loading()" class="inline-flex items-center rounded-md border border-gray-300 bg-white px-4 py-2 text-sm font-medium text-gray-700 hover:bg-gray-50 disabled:opacity-50">Previous</button>
          <button type="button" (click)="nextPage()" [disabled]="currentPage() >= totalPages() - 1 || loading()" class="inline-flex items-center rounded-md border border-gray-300 bg-white px-4 py-2 text-sm font-medium text-gray-700 hover:bg-gray-50 disabled:opacity-50">Next</button>
        </div>
      </div>
    </div>
  `
})
export class ReviewListComponent implements OnInit {
  private reviewService = inject(ReviewService);
  private toastr = inject(ToastrService);

  readonly filters: ReadonlyArray<{ value: ReviewFilter; label: string }> = [
    { value: 'PENDING', label: 'Pending' },
    { value: 'APPROVED', label: 'Approved' },
    { value: 'REJECTED', label: 'Rejected' },
    { value: 'ALL', label: 'All' },
  ];

  reviews = signal<AdminReview[]>([]);
  filter = signal<ReviewFilter>('PENDING');
  loading = signal(true);
  error = signal('');

  currentPage = signal(0);
  totalPages = signal(0);
  totalElements = signal(0);
  readonly pageSize = 20;

  /** The row whose action is in flight; its buttons are disabled meanwhile. */
  busyId = signal<string | null>(null);
  /** The row showing the reject note box. */
  rejectingId = signal<string | null>(null);
  rejectNote = '';

  /** Guards against a slow response for an earlier filter or page overwriting a later one. */
  private loadSeq = 0;

  ngOnInit() {
    this.load();
  }

  load() {
    const seq = ++this.loadSeq;
    const filter = this.filter();
    this.loading.set(true);
    this.error.set('');
    this.reviewService.getReviews(filter === 'ALL' ? null : filter, this.currentPage(), this.pageSize).subscribe({
      next: (page) => {
        if (seq !== this.loadSeq) return;
        const rows = page?.content ?? [];
        // Moderating the last row of the last page leaves that page empty: step back once.
        if (rows.length === 0 && this.currentPage() > 0) {
          this.currentPage.update(p => p - 1);
          this.load();
          return;
        }
        this.reviews.set(rows);
        this.totalPages.set(page?.totalPages ?? 0);
        this.totalElements.set(page?.totalElements ?? 0);
        this.loading.set(false);
      },
      error: (err) => {
        if (seq !== this.loadSeq) return;
        console.error('Failed to load reviews', err);
        this.reviews.set([]);
        this.error.set(err?.error?.message || 'Could not load the reviews.');
        this.loading.set(false);
      }
    });
  }

  setFilter(filter: ReviewFilter) {
    if (this.filter() === filter) return;
    this.filter.set(filter);
    this.currentPage.set(0);
    this.cancelReject();
    this.reviews.set([]);
    this.load();
  }

  nextPage() {
    if (this.currentPage() < this.totalPages() - 1) {
      this.currentPage.update(p => p + 1);
      this.load();
    }
  }

  prevPage() {
    if (this.currentPage() > 0) {
      this.currentPage.update(p => p - 1);
      this.load();
    }
  }

  approve(review: AdminReview) {
    this.busyId.set(review.id);
    this.reviewService.approve(review.id).subscribe({
      next: () => {
        this.busyId.set(null);
        this.toastr.success('Review approved. It now shows on the product page.');
        this.load();
      },
      error: (err) => {
        this.busyId.set(null);
        console.error('Failed to approve review', err);
        this.toastr.error(err?.error?.message || 'Could not approve the review.');
      }
    });
  }

  askReject(review: AdminReview) {
    this.rejectNote = '';
    this.rejectingId.set(review.id);
  }

  cancelReject() {
    this.rejectingId.set(null);
    this.rejectNote = '';
  }

  confirmReject(review: AdminReview) {
    if (this.busyId() === review.id) return;
    this.busyId.set(review.id);
    this.reviewService.reject(review.id, this.rejectNote.trim() || undefined).subscribe({
      next: () => {
        this.busyId.set(null);
        this.cancelReject();
        this.toastr.success('Review rejected. It is hidden from the storefront.');
        this.load();
      },
      error: (err) => {
        this.busyId.set(null);
        console.error('Failed to reject review', err);
        this.toastr.error(err?.error?.message || 'Could not reject the review.');
      }
    });
  }

  remove(review: AdminReview) {
    if (!confirm('Delete this review permanently? This cannot be undone.')) return;
    this.busyId.set(review.id);
    this.reviewService.delete(review.id).subscribe({
      next: () => {
        this.busyId.set(null);
        this.toastr.success('Review deleted.');
        this.load();
      },
      error: (err) => {
        this.busyId.set(null);
        console.error('Failed to delete review', err);
        this.toastr.error(err?.error?.message || 'Could not delete the review.');
      }
    });
  }

  stars(rating: number | null): string {
    const n = Math.max(0, Math.min(5, Math.round(rating ?? 0)));
    return '★'.repeat(n) + '☆'.repeat(5 - n);
  }

  statusClass(status: ReviewStatus | string): string {
    switch (status) {
      case 'APPROVED': return 'bg-emerald-100 text-emerald-800';
      case 'PENDING': return 'bg-amber-100 text-amber-800';
      case 'REJECTED': return 'bg-red-100 text-red-800';
      default: return 'bg-gray-100 text-gray-700';
    }
  }

  emptyText(): string {
    switch (this.filter()) {
      case 'PENDING': return 'No reviews are waiting for approval.';
      case 'APPROVED': return 'No approved reviews.';
      case 'REJECTED': return 'No rejected reviews.';
      default: return 'No reviews yet.';
    }
  }
}
