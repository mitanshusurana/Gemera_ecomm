import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { Observable } from 'rxjs';
import { environment } from '../../environments/environment';

export const LEAD_STAGES = ['NEW', 'CONTACTED', 'REPLIED', 'QUALIFIED', 'QUOTED', 'WON', 'LOST', 'DO_NOT_CONTACT'] as const;
export type LeadStage = (typeof LEAD_STAGES)[number];
export const LEAD_TYPES = ['RETAILER', 'WHOLESALER', 'DESIGNER', 'EXPORTER', 'CORPORATE', 'INFLUENCER', 'CONSUMER', 'OTHER'] as const;
export type LeadType = (typeof LEAD_TYPES)[number];

/** Mirrors GrowthDtos.LeadResponse. */
export interface Lead {
  id: string;
  name: string;
  businessName: string | null;
  type: LeadType | null;
  city: string | null;
  country: string | null;
  phone: string | null;
  email: string | null;
  instagram: string | null;
  website: string | null;
  source: string | null;
  sourceUrl: string | null;
  interest: string | null;
  notes: string | null;
  suggestedMessage: string | null;
  stage: LeadStage;
  score: number | null;
  assignedTo: string | null;
  lastContactedAt: string | null;
  nextFollowUpAt: string | null;
  createdBy: string | null;
  createdAt: string;
  updatedAt: string | null;
  whatsappUrl: string | null;
}

export type LeadRequest = Partial<Omit<Lead, 'id' | 'createdAt' | 'updatedAt' | 'createdBy' | 'whatsappUrl' | 'lastContactedAt'>>;

export interface LeadSummary {
  byStage: Record<LeadStage, number>;
  createdLast7Days: number;
  followUpsDue: number;
}

export const SOCIAL_CHANNELS = ['INSTAGRAM', 'FACEBOOK', 'WHATSAPP_STATUS'] as const;
export type SocialChannel = (typeof SOCIAL_CHANNELS)[number];
export const SOCIAL_STATUSES = ['DRAFT', 'APPROVED', 'PUBLISHING', 'PUBLISHED', 'FAILED', 'CANCELLED'] as const;
export type SocialStatus = (typeof SOCIAL_STATUSES)[number];

/** Mirrors GrowthDtos.SocialPostResponse. */
export interface SocialPost {
  id: string;
  channel: SocialChannel;
  status: SocialStatus;
  productId: string | null;
  productName: string | null;
  imageUrl: string | null;
  caption: string;
  scheduledAt: string | null;
  publishedAt: string | null;
  externalId: string | null;
  permalink: string | null;
  lastError: string | null;
  attempts: number;
  createdBy: string | null;
  createdAt: string;
}

export interface SocialPostRequest {
  channel?: SocialChannel;
  productId?: string | null;
  imageUrl?: string | null;
  caption?: string;
  scheduledAt?: string | null;
  approve?: boolean;
}

export interface SocialQueueStatus {
  instagramConfigured: boolean;
  facebookConfigured: boolean;
  autoPublish: boolean;
  counts: Record<SocialStatus, number>;
}

interface Page<T> {
  content: T[];
  totalElements: number;
}

/** Leads and the social queue (AdminLeadController, AdminSocialController). */
@Injectable({ providedIn: 'root' })
export class GrowthService {
  private http = inject(HttpClient);
  private leadsUrl = `${environment.apiUrl}/admin/leads`;
  private socialUrl = `${environment.apiUrl}/admin/social-posts`;

  leads(stage: LeadStage | '', q: string, page = 0): Observable<Page<Lead>> {
    let params = new HttpParams().set('page', page).set('size', 50);
    if (stage) params = params.set('stage', stage);
    if (q.trim()) params = params.set('q', q.trim());
    return this.http.get<Page<Lead>>(this.leadsUrl, { params });
  }

  leadSummary(): Observable<LeadSummary> {
    return this.http.get<LeadSummary>(`${this.leadsUrl}/summary`);
  }

  createLead(body: LeadRequest): Observable<{ lead: Lead; duplicate: boolean }> {
    return this.http.post<{ lead: Lead; duplicate: boolean }>(this.leadsUrl, body);
  }

  updateLead(id: string, body: LeadRequest): Observable<Lead> {
    return this.http.put<Lead>(`${this.leadsUrl}/${id}`, body);
  }

  moveLead(id: string, stage: LeadStage, note?: string, nextFollowUpAt?: string | null): Observable<Lead> {
    return this.http.post<Lead>(`${this.leadsUrl}/${id}/stage`, { stage, note, nextFollowUpAt });
  }

  deleteLead(id: string): Observable<void> {
    return this.http.delete<void>(`${this.leadsUrl}/${id}`);
  }

  posts(status: SocialStatus | '', channel: SocialChannel | '', page = 0): Observable<Page<SocialPost>> {
    let params = new HttpParams().set('page', page).set('size', 50);
    if (status) params = params.set('status', status);
    if (channel) params = params.set('channel', channel);
    return this.http.get<Page<SocialPost>>(this.socialUrl, { params });
  }

  socialStatus(): Observable<SocialQueueStatus> {
    return this.http.get<SocialQueueStatus>(`${this.socialUrl}/status`);
  }

  createPost(body: SocialPostRequest): Observable<SocialPost> {
    return this.http.post<SocialPost>(this.socialUrl, body);
  }

  updatePost(id: string, body: SocialPostRequest): Observable<SocialPost> {
    return this.http.put<SocialPost>(`${this.socialUrl}/${id}`, body);
  }

  approvePost(id: string): Observable<SocialPost> {
    return this.http.post<SocialPost>(`${this.socialUrl}/${id}/approve`, {});
  }

  cancelPost(id: string): Observable<SocialPost> {
    return this.http.post<SocialPost>(`${this.socialUrl}/${id}/cancel`, {});
  }

  markPublished(id: string, permalink?: string): Observable<SocialPost> {
    return this.http.post<SocialPost>(`${this.socialUrl}/${id}/mark-published`, { permalink });
  }
}
