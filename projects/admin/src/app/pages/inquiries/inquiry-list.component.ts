import { Component, OnInit, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { HttpClient } from '@angular/common/http';
import { environment } from '../../../environments/environment';
import { FormsModule } from '@angular/forms';
import { ToastrService } from 'ngx-toastr';
import { Router } from '@angular/router';
import { AuthService } from '../../services/auth.service';

export interface CustomInquiry {
  /** A UUID, like every record. */
  id: string;
  name: string;
  email: string;
  phone: string;
  concept: string;
  attachmentUrl: string;
  status: string;
  createdAt: string;
}

@Component({
  selector: 'app-inquiry-list',
  standalone: true,
  imports: [CommonModule, FormsModule],
  template: `
    <div class="p-6 max-w-7xl mx-auto">
      <div class="flex justify-between items-center mb-6">
        <h1 class="text-2xl font-bold text-ink">Custom Design Inquiries</h1>
      </div>

      <div class="bg-surface rounded-lg shadow overflow-hidden">
        <table class="min-w-full divide-y divide-gray-200">
          <thead class="bg-surface">
            <tr>
              <th class="px-6 py-3 text-left text-xs font-medium text-ink uppercase tracking-wider">Date</th>
              <th class="px-6 py-3 text-left text-xs font-medium text-ink uppercase tracking-wider">Customer</th>
              <th class="px-6 py-3 text-left text-xs font-medium text-ink uppercase tracking-wider">Concept</th>
              <th class="px-6 py-3 text-left text-xs font-medium text-ink uppercase tracking-wider">Attachment</th>
              <th class="px-6 py-3 text-left text-xs font-medium text-ink uppercase tracking-wider">Status</th>
              <th class="px-6 py-3 text-left text-xs font-medium text-ink uppercase tracking-wider">Actions</th>
            </tr>
          </thead>
          <tbody class="bg-surface divide-y divide-gray-200">
            <tr *ngFor="let inq of inquiries()">
              <td class="px-6 py-4 whitespace-nowrap text-sm text-ink">
                {{ inq.createdAt | date:'mediumDate' }}
              </td>
              <td class="px-6 py-4 whitespace-nowrap">
                <div class="text-sm font-medium text-ink">{{ inq.name }}</div>
                <div class="text-sm text-ink">{{ inq.email }}</div>
                <div class="text-sm text-ink">{{ inq.phone }}</div>
              </td>
              <td class="px-6 py-4">
                <div class="text-sm text-ink max-w-xs truncate" [title]="inq.concept">{{ inq.concept }}</div>
              </td>
              <td class="px-6 py-4 whitespace-nowrap">
                <a *ngIf="inq.attachmentUrl" [href]="inq.attachmentUrl" target="_blank" class="text-indigo-600 hover:text-indigo-900">View File</a>
                <span *ngIf="!inq.attachmentUrl" class="text-ink">-</span>
              </td>
              <td class="px-6 py-4 whitespace-nowrap">
                <span class="px-2 inline-flex text-xs leading-5 font-semibold rounded-full"
                  [ngClass]="{
                    'bg-yellow-100 text-yellow-800': inq.status === 'PENDING',
                    'bg-blue-100 text-blue-800': inq.status === 'REVIEWED',
                    'bg-green-100 text-green-800': inq.status === 'CONTACTED',
                    'bg-surface text-ink': inq.status === 'CLOSED'
                  }">
                  {{ inq.status }}
                </span>
              </td>
              <td class="px-6 py-4 whitespace-nowrap text-sm font-medium">
                <select [ngModel]="inq.status" (ngModelChange)="updateStatus(inq.id, $event)" class="text-sm border-ink rounded-md shadow-sm focus:border-indigo-500 focus:ring-indigo-500">
                  <option value="PENDING">Pending</option>
                  <option value="REVIEWED">Reviewed</option>
                  <option value="CONTACTED">Contacted</option>
                  <option value="CLOSED">Closed</option>
                </select>
                <button *ngIf="canSell && inq.status !== 'CLOSED'" type="button" (click)="createSale(inq)" class="ml-3 text-sm font-medium text-emerald-700 hover:underline" title="Open the counter sale with this customer and a custom piece filled in">Create sale</button>
              </td>
            </tr>
            <tr *ngIf="inquiries().length === 0">
              <td colspan="6" class="px-6 py-4 text-center text-sm text-ink">No inquiries found.</td>
            </tr>
          </tbody>
        </table>
      </div>
    </div>
  `
})
export class InquiryListComponent implements OnInit {
  private http = inject(HttpClient);
  private toastr = inject(ToastrService);
  private router = inject(Router);
  /** A counter sale needs orders.write; staff without it do not get the button. */
  readonly canSell = inject(AuthService).can('orders.write');
  inquiries = signal<CustomInquiry[]>([]);

  ngOnInit() {
    this.loadInquiries();
  }

  loadInquiries() {
    this.http.get<CustomInquiry[]>(`${environment.apiUrl}/inquiries`).subscribe({
      next: (data) => this.inquiries.set(data),
      error: (err) => console.error('Failed to load inquiries', err)
    });
  }

  /**
   * Once the design and price are agreed, the sale is recorded on the counter
   * sale screen, which opens with this customer and a custom piece filled in.
   * The details travel in the navigation state, not in the address bar.
   * Recording the sale closes the enquiry.
   */
  createSale(inq: CustomInquiry) {
    this.router.navigate(['/orders/counter'], {
      state: { inquiry: { id: inq.id, name: inq.name, email: inq.email, phone: inq.phone, concept: inq.concept } },
    });
  }

  updateStatus(id: string, status: string) {
    this.http.patch(`${environment.apiUrl}/inquiries/${id}/status`, { status }).subscribe({
      next: () => this.loadInquiries(),
      error: (err) => {
        // The select already shows the new value; reload so it shows what was saved.
        console.error('Failed to update status', err);
        this.toastr.error(err?.error?.message || 'Could not update the inquiry status.');
        this.loadInquiries();
      }
    });
  }
}
