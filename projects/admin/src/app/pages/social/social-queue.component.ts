import { Component, DestroyRef, inject, OnInit } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import {
  GrowthService, SOCIAL_CHANNELS, SOCIAL_STATUSES, SocialChannel, SocialPost, SocialPostRequest, SocialQueueStatus, SocialStatus,
} from '../../services/growth.service';

/**
 * Social queue. The post-of-the-day cloud team writes captions here; approved Instagram and
 * Facebook posts publish themselves at their time; WhatsApp status lines are copied by hand.
 */
@Component({
  selector: 'app-social-queue',
  standalone: true,
  imports: [CommonModule, FormsModule],
  template: `
  <div class="px-4 sm:px-6 lg:px-8 pb-12">
    <div class="sm:flex sm:items-center py-6">
      <div class="sm:flex-auto">
        <h1 class="text-xl font-semibold text-ink">Social</h1>
        <p class="mt-2 text-sm text-ink/70">Posts written by the marketing team and by you. Approved Instagram and Facebook posts go out on their own at the scheduled time; WhatsApp status lines are copied and posted from the phone.</p>
      </div>
      <div class="mt-4 sm:mt-0 sm:ml-16 sm:flex-none">
        <button type="button" (click)="formOpen ? (formOpen = false) : openCreate()"
                class="inline-flex items-center gap-2 rounded-md bg-primary px-4 py-2 text-sm font-medium text-surface shadow-sm hover:bg-primary/90">
          <span class="material-symbols-outlined text-[18px]">{{ formOpen ? 'close' : 'add_photo_alternate' }}</span>
          {{ formOpen ? 'Close' : 'New post' }}
        </button>
      </div>
    </div>

    <div *ngIf="status" class="mb-6 rounded-xl border border-ink/20 p-4 text-sm text-ink space-y-1">
      <p>Instagram: <strong>{{ status.instagramConfigured ? 'connected' : 'not connected' }}</strong> ·
         Facebook: <strong>{{ status.facebookConfigured ? 'connected' : 'not connected' }}</strong> ·
         Posts from the marketing team: <strong>{{ status.autoPublish ? 'publish without review' : 'wait for your approval' }}</strong></p>
      <p class="text-xs text-ink/60" *ngIf="!status.instagramConfigured || !status.facebookConfigured">
        A channel that is not connected keeps its approved posts waiting. Connecting needs META_SOCIAL_ACCESS_TOKEN with META_INSTAGRAM_USER_ID and / or META_FACEBOOK_PAGE_ID on the API server.</p>
      <p class="text-xs text-ink/60">Change review with the <code>socialAutoPublish</code> setting (true or false).</p>
    </div>

    <div *ngIf="error" class="mb-4 rounded-lg border border-red-200 bg-red-50 p-4 text-sm text-red-800">{{ error }}</div>
    <div *ngIf="message" class="mb-4 rounded-lg border border-emerald-200 bg-emerald-50 p-4 text-sm text-emerald-900 flex justify-between">
      <span>{{ message }}</span><button type="button" class="underline text-xs" (click)="message = ''">Dismiss</button>
    </div>

    <form *ngIf="formOpen" (ngSubmit)="save()" class="mb-6 bg-surface rounded-xl border border-ink/20 shadow-sm p-6 space-y-4">
      <h2 class="text-lg font-bold text-ink">{{ editingId ? 'Edit post' : 'New post' }}</h2>
      <div class="grid grid-cols-1 gap-4 sm:grid-cols-6">
        <label class="sm:col-span-2 text-sm font-medium text-ink">Channel
          <select name="channel" [(ngModel)]="form.channel" class="mt-1 block w-full rounded-md border-gray-300 shadow-sm sm:text-sm">
            <option *ngFor="let c of channels" [value]="c">{{ label(c) }}</option>
          </select></label>
        <label class="sm:col-span-2 text-sm font-medium text-ink">Product id
          <input name="productId" [(ngModel)]="form.productId" placeholder="Uses the product's first photo" class="mt-1 block w-full rounded-md border-gray-300 shadow-sm sm:text-sm" /></label>
        <label class="sm:col-span-2 text-sm font-medium text-ink">Publish at
          <input name="scheduledAt" type="datetime-local" [(ngModel)]="form.scheduledAt" class="mt-1 block w-full rounded-md border-gray-300 shadow-sm sm:text-sm" /></label>
        <label class="sm:col-span-6 text-sm font-medium text-ink">Image URL (https, JPEG or PNG; optional with a product)
          <input name="imageUrl" [(ngModel)]="form.imageUrl" class="mt-1 block w-full rounded-md border-gray-300 shadow-sm sm:text-sm" /></label>
        <label class="sm:col-span-6 text-sm font-medium text-ink">Caption *
          <textarea name="caption" rows="6" maxlength="2200" [(ngModel)]="form.caption" class="mt-1 block w-full rounded-md border-gray-300 shadow-sm sm:text-sm"></textarea>
          <span class="text-xs text-ink/50">{{ (form.caption || '').length }} / 2200</span></label>
      </div>
      <label class="flex items-center gap-2 text-sm text-ink" *ngIf="!editingId">
        <input type="checkbox" name="approve" [(ngModel)]="form.approve" /> Approve now (publishes at the time above, or within five minutes)</label>
      <p *ngIf="formError" class="text-sm text-red-700">{{ formError }}</p>
      <div class="flex gap-3">
        <button type="submit" [disabled]="saving" class="rounded-md bg-primary px-4 py-2 text-sm font-medium text-surface disabled:opacity-50">{{ saving ? 'Saving…' : 'Save' }}</button>
        <button type="button" (click)="formOpen = false" class="rounded-md border border-ink/20 px-4 py-2 text-sm">Cancel</button>
      </div>
    </form>

    <div class="mb-4 flex flex-wrap gap-3 items-end">
      <label class="text-sm text-ink">Status
        <select [(ngModel)]="statusFilter" (ngModelChange)="load()" class="mt-1 block rounded-md border-gray-300 shadow-sm sm:text-sm">
          <option value="">All</option>
          <option *ngFor="let s of statuses" [value]="s">{{ label(s) }} <ng-container *ngIf="status">({{ status.counts[s] || 0 }})</ng-container></option>
        </select></label>
      <label class="text-sm text-ink">Channel
        <select [(ngModel)]="channelFilter" (ngModelChange)="load()" class="mt-1 block rounded-md border-gray-300 shadow-sm sm:text-sm">
          <option value="">All</option>
          <option *ngFor="let c of channels" [value]="c">{{ label(c) }}</option>
        </select></label>
    </div>

    <p *ngIf="loading" class="text-sm text-ink/60">Loading…</p>
    <p *ngIf="!loading && !posts.length" class="text-sm text-ink/60">Nothing in the queue.</p>

    <div class="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
      <div *ngFor="let p of posts" class="rounded-xl border border-ink/20 bg-surface overflow-hidden flex flex-col">
        <img *ngIf="p.imageUrl" [src]="p.imageUrl" [alt]="p.productName || 'Post image'" class="aspect-square w-full object-cover bg-ink/5" loading="lazy" />
        <div class="p-4 flex-1 flex flex-col gap-2">
          <div class="flex items-center justify-between text-xs">
            <span class="font-medium text-ink">{{ label(p.channel) }}<span *ngIf="p.productName" class="text-ink/60"> · {{ p.productName }}</span></span>
            <span class="rounded-full border border-ink/20 px-2 py-0.5">{{ label(p.status) }}</span>
          </div>
          <p class="text-sm text-ink whitespace-pre-line line-clamp-6">{{ p.caption }}</p>
          <p class="text-xs text-ink/60">
            <span *ngIf="p.scheduledAt">For {{ p.scheduledAt | date:'d MMM, h:mm a' }}</span>
            <span *ngIf="p.publishedAt"> · out {{ p.publishedAt | date:'d MMM, h:mm a' }}</span>
            <span *ngIf="p.createdBy"> · by {{ p.createdBy }}</span>
          </p>
          <p *ngIf="p.lastError" class="text-xs text-red-700">{{ p.lastError }}</p>
          <a *ngIf="p.permalink" [href]="p.permalink" target="_blank" rel="noopener" class="text-xs underline">View post</a>
          <div class="mt-auto flex flex-wrap gap-2 pt-2">
            <button type="button" *ngIf="p.status === 'DRAFT' || p.status === 'FAILED'" (click)="approve(p)" class="rounded-md bg-primary px-3 py-1.5 text-xs font-medium text-surface">Approve</button>
            <button type="button" (click)="copy(p.caption)" class="rounded-md border border-ink/20 px-3 py-1.5 text-xs">Copy</button>
            <button type="button" *ngIf="p.channel === 'WHATSAPP_STATUS' && p.status !== 'PUBLISHED' && p.status !== 'CANCELLED'" (click)="posted(p)" class="rounded-md border border-ink/20 px-3 py-1.5 text-xs">Mark posted</button>
            <button type="button" *ngIf="p.status === 'DRAFT' || p.status === 'APPROVED' || p.status === 'FAILED'" (click)="openEdit(p)" class="rounded-md border border-ink/20 px-3 py-1.5 text-xs">Edit</button>
            <button type="button" *ngIf="p.status === 'DRAFT' || p.status === 'APPROVED' || p.status === 'FAILED'" (click)="cancel(p)" class="rounded-md border border-ink/20 px-3 py-1.5 text-xs">Cancel</button>
          </div>
        </div>
      </div>
    </div>
  </div>
  `,
})
export class SocialQueueComponent implements OnInit {
  private growth = inject(GrowthService);
  private destroyRef = inject(DestroyRef);

  readonly channels = SOCIAL_CHANNELS;
  readonly statuses = SOCIAL_STATUSES;

  posts: SocialPost[] = [];
  status: SocialQueueStatus | null = null;
  statusFilter: SocialStatus | '' = '';
  channelFilter: SocialChannel | '' = '';
  loading = true;
  error = '';
  message = '';

  formOpen = false;
  editingId: string | null = null;
  form: SocialPostRequest = {};
  saving = false;
  formError = '';

  ngOnInit() {
    this.load();
  }

  load() {
    this.loading = true;
    this.error = '';
    this.growth.posts(this.statusFilter, this.channelFilter).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: res => { this.posts = res.content; this.loading = false; },
      error: () => { this.error = 'Could not load the queue.'; this.loading = false; },
    });
    this.growth.socialStatus().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: s => this.status = s,
      error: () => this.status = null,
    });
  }

  label(v: string): string {
    if (v === 'WHATSAPP_STATUS') return 'WhatsApp status';
    return v.replace(/_/g, ' ').toLowerCase().replace(/^./, c => c.toUpperCase());
  }

  openCreate() {
    this.editingId = null;
    this.form = { channel: 'INSTAGRAM', approve: false };
    this.formError = '';
    this.formOpen = true;
  }

  openEdit(p: SocialPost) {
    this.editingId = p.id;
    this.form = {
      channel: p.channel, productId: p.productId, imageUrl: p.productId ? null : p.imageUrl, caption: p.caption,
      scheduledAt: p.scheduledAt ? p.scheduledAt.slice(0, 16) : null,
    };
    this.formError = '';
    this.formOpen = true;
  }

  save() {
    this.saving = true;
    this.formError = '';
    const body: SocialPostRequest = {
      ...this.form,
      productId: this.form.productId?.trim() || null,
      imageUrl: this.form.imageUrl?.trim() || (this.editingId ? '' : null),
      scheduledAt: this.form.scheduledAt ? this.form.scheduledAt.length === 16 ? this.form.scheduledAt + ':00' : this.form.scheduledAt : null,
    };
    const req = this.editingId ? this.growth.updatePost(this.editingId, body) : this.growth.createPost(body);
    req.subscribe({
      next: () => { this.saving = false; this.formOpen = false; this.message = 'Post saved.'; this.load(); },
      error: (err: { error?: { detail?: string } }) => { this.saving = false; this.formError = err?.error?.detail || 'Could not save.'; },
    });
  }

  approve(p: SocialPost) {
    this.growth.approvePost(p.id).subscribe({ next: u => { Object.assign(p, u); this.message = 'Approved.'; }, error: () => this.error = 'Could not approve.' });
  }

  cancel(p: SocialPost) {
    this.growth.cancelPost(p.id).subscribe({ next: u => Object.assign(p, u), error: () => this.error = 'Could not cancel.' });
  }

  posted(p: SocialPost) {
    this.growth.markPublished(p.id).subscribe({ next: u => Object.assign(p, u), error: () => this.error = 'Could not update.' });
  }

  copy(text: string) {
    navigator.clipboard?.writeText(text).then(() => this.message = 'Copied.');
  }
}
