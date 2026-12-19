import { Component, DestroyRef, inject, OnInit } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { AuthService } from '../../services/auth.service';
import {
  GrowthService, Lead, LEAD_STAGES, LEAD_TYPES, LeadRequest, LeadStage, LeadSummary,
} from '../../services/growth.service';

/**
 * Leads pipeline. The lead-scout cloud team adds leads with a ready first message; staff open
 * WhatsApp or e-mail with it, send it themselves, and move the lead along the stages.
 */
@Component({
  selector: 'app-lead-list',
  standalone: true,
  imports: [CommonModule, FormsModule],
  template: `
  <div class="px-4 sm:px-6 lg:px-8 pb-12">
    <div class="sm:flex sm:items-center py-6">
      <div class="sm:flex-auto">
        <h1 class="text-xl font-semibold text-ink">Leads</h1>
        <p class="mt-2 text-sm text-ink/70">Prospective buyers found by the lead scout, captured from the website, or added here. Send the first message yourself, then move the lead along.</p>
      </div>
      <div class="mt-4 sm:mt-0 sm:ml-16 sm:flex-none" *ngIf="canWrite">
        <button type="button" (click)="formOpen ? closeForm() : openCreate()"
                class="inline-flex items-center gap-2 rounded-md bg-primary px-4 py-2 text-sm font-medium text-surface shadow-sm hover:bg-primary/90">
          <span class="material-symbols-outlined text-[18px]">{{ formOpen ? 'close' : 'person_add' }}</span>
          {{ formOpen ? 'Close' : 'Add lead' }}
        </button>
      </div>
    </div>

    <div *ngIf="error" class="mb-4 rounded-lg border border-red-200 bg-red-50 p-4 text-sm text-red-800">{{ error }}</div>
    <div *ngIf="message" class="mb-4 rounded-lg border border-emerald-200 bg-emerald-50 p-4 text-sm text-emerald-900 flex justify-between">
      <span>{{ message }}</span><button type="button" class="underline text-xs" (click)="message = ''">Dismiss</button>
    </div>

    <!-- Pipeline counts -->
    <div *ngIf="summary" class="mb-6 grid grid-cols-2 gap-3 sm:grid-cols-5">
      <button type="button" *ngFor="let s of pipelineStages" (click)="setStage(s)"
              class="rounded-xl border p-3 text-left" [class.border-primary]="stage === s" [class.border-ink/20]="stage !== s">
        <p class="text-xs text-ink/60">{{ label(s) }}</p>
        <p class="text-2xl font-semibold text-ink">{{ summary.byStage[s] || 0 }}</p>
      </button>
      <div class="rounded-xl border border-ink/20 p-3">
        <p class="text-xs text-ink/60">Added in 7 days</p>
        <p class="text-2xl font-semibold text-ink">{{ summary.createdLast7Days }}</p>
      </div>
      <div class="rounded-xl border border-ink/20 p-3">
        <p class="text-xs text-ink/60">Follow-ups due</p>
        <p class="text-2xl font-semibold" [class.text-red-700]="summary.followUpsDue > 0" [class.text-ink]="!summary.followUpsDue">{{ summary.followUpsDue }}</p>
      </div>
    </div>

    <!-- Add / edit form -->
    <form *ngIf="formOpen" (ngSubmit)="save()" class="mb-6 bg-surface rounded-xl border border-ink/20 shadow-sm p-6 space-y-4">
      <h2 class="text-lg font-bold text-ink">{{ editingId ? 'Edit lead' : 'New lead' }}</h2>
      <div class="grid grid-cols-1 gap-4 sm:grid-cols-6">
        <label class="sm:col-span-2 text-sm font-medium text-ink">Name *
          <input name="name" [(ngModel)]="form.name" required class="mt-1 block w-full rounded-md border-gray-300 shadow-sm sm:text-sm" /></label>
        <label class="sm:col-span-2 text-sm font-medium text-ink">Business
          <input name="businessName" [(ngModel)]="form.businessName" class="mt-1 block w-full rounded-md border-gray-300 shadow-sm sm:text-sm" /></label>
        <label class="sm:col-span-2 text-sm font-medium text-ink">Type
          <select name="type" [(ngModel)]="form.type" class="mt-1 block w-full rounded-md border-gray-300 shadow-sm sm:text-sm">
            <option *ngFor="let t of types" [value]="t">{{ label(t) }}</option>
          </select></label>
        <label class="sm:col-span-2 text-sm font-medium text-ink">Phone
          <input name="phone" [(ngModel)]="form.phone" class="mt-1 block w-full rounded-md border-gray-300 shadow-sm sm:text-sm" /></label>
        <label class="sm:col-span-2 text-sm font-medium text-ink">E-mail
          <input name="email" type="email" [(ngModel)]="form.email" class="mt-1 block w-full rounded-md border-gray-300 shadow-sm sm:text-sm" /></label>
        <label class="sm:col-span-2 text-sm font-medium text-ink">Instagram
          <input name="instagram" [(ngModel)]="form.instagram" placeholder="@handle" class="mt-1 block w-full rounded-md border-gray-300 shadow-sm sm:text-sm" /></label>
        <label class="sm:col-span-2 text-sm font-medium text-ink">Website
          <input name="website" [(ngModel)]="form.website" class="mt-1 block w-full rounded-md border-gray-300 shadow-sm sm:text-sm" /></label>
        <label class="sm:col-span-2 text-sm font-medium text-ink">City
          <input name="city" [(ngModel)]="form.city" class="mt-1 block w-full rounded-md border-gray-300 shadow-sm sm:text-sm" /></label>
        <label class="sm:col-span-2 text-sm font-medium text-ink">Interested in
          <input name="interest" [(ngModel)]="form.interest" placeholder="e.g. loose emeralds, bridal sets" class="mt-1 block w-full rounded-md border-gray-300 shadow-sm sm:text-sm" /></label>
        <label class="sm:col-span-6 text-sm font-medium text-ink">First message
          <textarea name="suggestedMessage" rows="3" [(ngModel)]="form.suggestedMessage" class="mt-1 block w-full rounded-md border-gray-300 shadow-sm sm:text-sm"></textarea></label>
        <label class="sm:col-span-6 text-sm font-medium text-ink">Notes
          <textarea name="notes" rows="3" [(ngModel)]="form.notes" class="mt-1 block w-full rounded-md border-gray-300 shadow-sm sm:text-sm"></textarea></label>
      </div>
      <p *ngIf="formError" class="text-sm text-red-700">{{ formError }}</p>
      <div class="flex gap-3">
        <button type="submit" [disabled]="saving" class="rounded-md bg-primary px-4 py-2 text-sm font-medium text-surface disabled:opacity-50">{{ saving ? 'Saving…' : 'Save' }}</button>
        <button type="button" (click)="closeForm()" class="rounded-md border border-ink/20 px-4 py-2 text-sm">Cancel</button>
      </div>
    </form>

    <!-- Filters -->
    <div class="mb-4 flex flex-wrap gap-3 items-end">
      <label class="text-sm text-ink">Stage
        <select [(ngModel)]="stage" (ngModelChange)="load()" class="mt-1 block rounded-md border-gray-300 shadow-sm sm:text-sm">
          <option value="">All</option>
          <option *ngFor="let s of stages" [value]="s">{{ label(s) }}</option>
        </select></label>
      <label class="text-sm text-ink flex-1 min-w-[200px]">Search
        <input [(ngModel)]="q" (keyup.enter)="load()" placeholder="Name, business, city, interest, phone, e-mail"
               class="mt-1 block w-full rounded-md border-gray-300 shadow-sm sm:text-sm" /></label>
      <button type="button" (click)="load()" class="rounded-md border border-ink/20 px-4 py-2 text-sm">Search</button>
    </div>

    <p *ngIf="loading" class="text-sm text-ink/60">Loading…</p>
    <p *ngIf="!loading && !leads.length" class="text-sm text-ink/60">No leads here yet.</p>

    <div class="space-y-3">
      <div *ngFor="let l of leads" class="rounded-xl border border-ink/20 bg-surface p-4">
        <div class="flex flex-wrap items-start justify-between gap-3">
          <div>
            <p class="font-semibold text-ink">{{ l.name }}<span *ngIf="l.businessName && l.businessName !== l.name" class="font-normal text-ink/70"> · {{ l.businessName }}</span></p>
            <p class="text-xs text-ink/60">
              {{ label(l.type || 'OTHER') }}<span *ngIf="l.city"> · {{ l.city }}</span><span *ngIf="l.interest"> · {{ l.interest }}</span>
              <span *ngIf="l.score !== null"> · fit {{ l.score }}</span> · from {{ l.source || 'manual' }} · {{ l.createdAt | date:'d MMM' }}
            </p>
            <p class="mt-1 text-xs text-ink/70 space-x-3">
              <span *ngIf="l.phone">{{ l.phone }}</span>
              <a *ngIf="l.email" [href]="'mailto:' + l.email" class="underline">{{ l.email }}</a>
              <a *ngIf="l.instagram" [href]="'https://instagram.com/' + l.instagram" target="_blank" rel="noopener" class="underline">&#64;{{ l.instagram }}</a>
              <a *ngIf="l.website" [href]="'https://' + l.website" target="_blank" rel="noopener" class="underline">{{ l.website }}</a>
              <a *ngIf="l.sourceUrl" [href]="l.sourceUrl" target="_blank" rel="noopener" class="underline">where found</a>
            </p>
            <p *ngIf="l.nextFollowUpAt" class="mt-1 text-xs" [class.text-red-700]="isDue(l)">Follow up {{ l.nextFollowUpAt | date:'d MMM, h:mm a' }}</p>
          </div>
          <span class="rounded-full border border-ink/20 px-3 py-1 text-xs font-medium text-ink">{{ label(l.stage) }}</span>
        </div>

        <p *ngIf="l.suggestedMessage" class="mt-3 rounded-lg bg-ink/5 p-3 text-sm text-ink whitespace-pre-line">{{ l.suggestedMessage }}</p>
        <p *ngIf="l.notes" class="mt-2 text-xs text-ink/60 whitespace-pre-line">{{ l.notes }}</p>

        <div *ngIf="canWrite" class="mt-3 flex flex-wrap gap-2">
          <a *ngIf="l.whatsappUrl && l.stage !== 'DO_NOT_CONTACT'" [href]="l.whatsappUrl" target="_blank" rel="noopener" (click)="contacted(l)"
             class="inline-flex items-center gap-1 rounded-md bg-primary px-3 py-1.5 text-xs font-medium text-surface">
            <span class="material-symbols-outlined text-[16px]">chat</span> WhatsApp
          </a>
          <a *ngIf="l.email && l.stage !== 'DO_NOT_CONTACT'" [href]="mailto(l)" (click)="contacted(l)"
             class="inline-flex items-center gap-1 rounded-md border border-ink/20 px-3 py-1.5 text-xs font-medium">
            <span class="material-symbols-outlined text-[16px]">mail</span> E-mail
          </a>
          <button type="button" *ngIf="l.suggestedMessage" (click)="copy(l.suggestedMessage)" class="rounded-md border border-ink/20 px-3 py-1.5 text-xs">Copy message</button>
          <select #to (change)="move(l, $any(to.value)); to.value = ''" class="rounded-md border-gray-300 text-xs py-1.5">
            <option value="">Move to…</option>
            <option *ngFor="let s of stages" [value]="s" [disabled]="s === l.stage">{{ label(s) }}</option>
          </select>
          <button type="button" (click)="openEdit(l)" class="rounded-md border border-ink/20 px-3 py-1.5 text-xs">Edit</button>
        </div>
      </div>
    </div>

    <div class="mt-6 flex items-center gap-3" *ngIf="total > leads.length || page > 0">
      <button type="button" [disabled]="page === 0" (click)="go(page - 1)" class="rounded-md border border-ink/20 px-3 py-1.5 text-sm disabled:opacity-40">Previous</button>
      <span class="text-sm text-ink/60">Page {{ page + 1 }} · {{ total }} leads</span>
      <button type="button" [disabled]="(page + 1) * 50 >= total" (click)="go(page + 1)" class="rounded-md border border-ink/20 px-3 py-1.5 text-sm disabled:opacity-40">Next</button>
    </div>
  </div>
  `,
})
export class LeadListComponent implements OnInit {
  private growth = inject(GrowthService);
  private auth = inject(AuthService);
  private destroyRef = inject(DestroyRef);

  readonly stages = LEAD_STAGES;
  readonly types = LEAD_TYPES;
  readonly pipelineStages: LeadStage[] = ['NEW', 'CONTACTED', 'REPLIED', 'QUALIFIED', 'QUOTED'];
  readonly canWrite = this.auth.can('leads.write');

  leads: Lead[] = [];
  summary: LeadSummary | null = null;
  total = 0;
  page = 0;
  stage: LeadStage | '' = '';
  q = '';
  loading = true;
  error = '';
  message = '';

  formOpen = false;
  editingId: string | null = null;
  form: LeadRequest = {};
  saving = false;
  formError = '';

  ngOnInit() {
    this.load();
  }

  load(page = 0) {
    this.page = page;
    this.loading = true;
    this.error = '';
    this.growth.leads(this.stage, this.q, page).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: res => { this.leads = res.content; this.total = res.totalElements; this.loading = false; },
      error: () => { this.error = 'Could not load leads.'; this.loading = false; },
    });
    this.growth.leadSummary().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: s => this.summary = s,
      error: () => this.summary = null,
    });
  }

  go(page: number) {
    this.load(page);
  }

  setStage(s: LeadStage) {
    this.stage = this.stage === s ? '' : s;
    this.load();
  }

  label(v: string): string {
    return v.replace(/_/g, ' ').toLowerCase().replace(/^./, c => c.toUpperCase());
  }

  isDue(l: Lead): boolean {
    return !!l.nextFollowUpAt && new Date(l.nextFollowUpAt).getTime() < Date.now();
  }

  mailto(l: Lead): string {
    const body = l.suggestedMessage ? `?subject=${encodeURIComponent('Caratloop')}&body=${encodeURIComponent(l.suggestedMessage)}` : '';
    return `mailto:${l.email}${body}`;
  }

  /** Opening WhatsApp or e-mail from a NEW lead marks it contacted (with a 3-day follow-up). */
  contacted(l: Lead) {
    if (l.stage === 'NEW') this.move(l, 'CONTACTED');
  }

  move(l: Lead, stage: LeadStage | '') {
    if (!stage || stage === l.stage) return;
    const note = stage === 'LOST' || stage === 'DO_NOT_CONTACT' ? (prompt('Reason (optional)') || undefined) : undefined;
    this.growth.moveLead(l.id, stage, note).subscribe({
      next: updated => { Object.assign(l, updated); this.refreshSummary(); },
      error: () => this.error = 'Could not change the stage.',
    });
  }

  copy(text: string) {
    navigator.clipboard?.writeText(text).then(() => this.message = 'Message copied.');
  }

  openCreate() {
    this.editingId = null;
    this.form = { type: 'RETAILER', source: 'manual' };
    this.formError = '';
    this.formOpen = true;
  }

  openEdit(l: Lead) {
    this.editingId = l.id;
    this.form = {
      name: l.name, businessName: l.businessName, type: l.type, phone: l.phone, email: l.email,
      instagram: l.instagram, website: l.website, city: l.city, interest: l.interest,
      suggestedMessage: l.suggestedMessage, notes: l.notes,
    };
    this.formError = '';
    this.formOpen = true;
  }

  closeForm() {
    this.formOpen = false;
    this.editingId = null;
  }

  save() {
    this.saving = true;
    this.formError = '';
    const done = (msg: string) => { this.saving = false; this.closeForm(); this.message = msg; this.load(this.page); };
    const fail = (err: { error?: { detail?: string } }) => { this.saving = false; this.formError = err?.error?.detail || 'Could not save.'; };
    if (this.editingId) {
      this.growth.updateLead(this.editingId, this.form).subscribe({ next: () => done('Lead saved.'), error: fail });
    } else {
      this.growth.createLead(this.form).subscribe({
        next: r => done(r.duplicate ? 'This person was already a lead; the missing details were added to it.' : 'Lead added.'),
        error: fail,
      });
    }
  }

  private refreshSummary() {
    this.growth.leadSummary().subscribe({ next: s => this.summary = s });
  }
}
