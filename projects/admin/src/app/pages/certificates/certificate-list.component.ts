import { Component, inject, OnDestroy, OnInit } from '@angular/core';
import { CommonModule } from '@angular/common';
import { HttpEventType } from '@angular/common/http';
import { FormBuilder, FormsModule, ReactiveFormsModule, Validators } from '@angular/forms';
import { Subscription } from 'rxjs';
import { environment } from '../../../environments/environment';
import { Certificate, CertificateRequest, CertificateService } from '../../services/certificate.service';

/** What the upload endpoint is asked to take for a certificate. */
const FILE_TYPES = ['application/pdf', 'image/jpeg', 'image/png', 'image/webp'];
const MAX_FILE_BYTES = 10 * 1024 * 1024;

/**
 * The certificate register: what the storefront's verify page answers from.
 * List with search, an inline add / edit form (like coupons), file upload
 * through the product upload endpoint, and delete with an inline confirm.
 */
@Component({
  selector: 'app-certificate-list',
  standalone: true,
  imports: [CommonModule, FormsModule, ReactiveFormsModule],
  templateUrl: './certificate-list.component.html'
})
export class CertificateListComponent implements OnInit, OnDestroy {
  private fb = inject(FormBuilder);
  private certificateService = inject(CertificateService);

  readonly storefrontUrl = environment.storefrontUrl.replace(/\/+$/, '');
  /** Same list the product form offers; any other lab name can be typed. */
  readonly labs = ['GIA', 'IGI', 'GRS', 'SSEF', 'Gubelin', 'GII', 'IGL'];

  certificates: Certificate[] = [];
  loading = true;
  error = '';

  /** Text in the search box, and the term the list on screen was loaded with. */
  search = '';
  appliedSearch = '';

  currentPage = 0;
  pageSize = 20;
  totalPages = 0;
  totalElements = 0;

  // Add / edit form
  formOpen = false;
  /** Certificate being edited, or null when adding. */
  editing: Certificate | null = null;
  saving = false;
  formError = '';
  savedMessage = '';

  // File upload (the saved value is `fileUrl`; the rest is progress and errors)
  fileUrl: string | null = null;
  uploading = false;
  uploadProgress = 0;
  uploadError = '';
  uploadedName = '';
  private uploadSub: Subscription | null = null;

  /**
   * The product link as it was loaded. Kept apart from the SKU box so a
   * linked product without a SKU stays linked until staff remove the link.
   */
  linkedProduct: { id: string; sku: string | null; name: string | null } | null = null;

  // Delete (inline confirm)
  confirmDeleteId: string | null = null;
  deleting = false;

  certificateForm = this.fb.nonNullable.group({
    lab: ['', [Validators.required, Validators.maxLength(100)]],
    reportNumber: ['', [Validators.required, Validators.maxLength(100), Validators.pattern(/^[^\/\\?#%]+$/)]],
    dateIssued: [''],
    productName: ['', [Validators.maxLength(255)]],
    carat: [null as number | null, [Validators.min(0.001)]],
    color: ['', [Validators.maxLength(255)]],
    clarity: ['', [Validators.maxLength(255)]],
    cut: ['', [Validators.maxLength(255)]],
    shape: ['', [Validators.maxLength(255)]],
    productSku: ['', [Validators.maxLength(100)]],
  });

  ngOnInit() {
    this.loadCertificates();
  }

  ngOnDestroy() {
    this.uploadSub?.unsubscribe();
  }

  // -------------------------------------------------------------------
  // List
  // -------------------------------------------------------------------

  loadCertificates() {
    this.loading = true;
    this.error = '';
    this.certificateService.getCertificates(this.appliedSearch, this.currentPage, this.pageSize).subscribe({
      next: (page) => {
        this.certificates = page?.content ?? [];
        this.totalPages = page?.totalPages ?? 0;
        this.totalElements = page?.totalElements ?? 0;
        this.loading = false;
        // Deleting the last row of the last page leaves an empty page behind; step back once.
        if (this.certificates.length === 0 && this.currentPage > 0 && this.currentPage >= this.totalPages) {
          this.currentPage = Math.max(this.totalPages - 1, 0);
          this.loadCertificates();
        }
      },
      error: (err) => {
        console.error('Failed to load certificates', err);
        this.error = err?.error?.message || 'Failed to load certificates.';
        this.loading = false;
      }
    });
  }

  applySearch() {
    this.appliedSearch = this.search.trim();
    this.currentPage = 0;
    this.loadCertificates();
  }

  clearSearch() {
    this.search = '';
    this.applySearch();
  }

  nextPage() {
    if (this.currentPage < this.totalPages - 1) {
      this.currentPage++;
      this.loadCertificates();
    }
  }

  prevPage() {
    if (this.currentPage > 0) {
      this.currentPage--;
      this.loadCertificates();
    }
  }

  // -------------------------------------------------------------------
  // Display helpers
  // -------------------------------------------------------------------

  isPdf(url: string | null | undefined): boolean {
    return !!url && url.split('?')[0].toLowerCase().endsWith('.pdf');
  }

  fileLabel(url: string | null | undefined): string {
    return this.isPdf(url) ? 'PDF' : 'Image';
  }

  /** The storefront's verify page for a report number, as a customer would open it. */
  verifyUrl(c: Certificate): string {
    return `${this.storefrontUrl}/verify-certificate?report=${encodeURIComponent(c.reportNumber)}`;
  }

  gradingLine(c: Certificate): string {
    const parts = [
      c.carat != null ? `${c.carat} ct` : '',
      c.shape ?? '',
      c.color ?? '',
      c.clarity ?? '',
      c.cut ?? '',
    ].filter(p => !!p);
    return parts.join(' · ');
  }

  invalid(control: string): boolean {
    const c = this.certificateForm.get(control);
    return !!c && c.invalid && (c.dirty || c.touched);
  }

  // -------------------------------------------------------------------
  // Add / edit
  // -------------------------------------------------------------------

  openCreate() {
    this.resetUpload();
    this.editing = null;
    this.formError = '';
    this.savedMessage = '';
    this.fileUrl = null;
    this.linkedProduct = null;
    this.certificateForm.reset({
      lab: '',
      reportNumber: '',
      dateIssued: '',
      productName: '',
      carat: null,
      color: '',
      clarity: '',
      cut: '',
      shape: '',
      productSku: '',
    });
    this.formOpen = true;
  }

  openEdit(certificate: Certificate) {
    this.resetUpload();
    this.editing = certificate;
    this.formError = '';
    this.savedMessage = '';
    this.fileUrl = certificate.fileUrl ?? null;
    this.linkedProduct = certificate.productId
      ? { id: certificate.productId, sku: certificate.productSku ?? null, name: certificate.linkedProductName ?? null }
      : null;
    this.certificateForm.reset({
      lab: certificate.lab ?? '',
      reportNumber: certificate.reportNumber ?? '',
      dateIssued: certificate.dateIssued ?? '',
      productName: certificate.productName ?? '',
      carat: certificate.carat ?? null,
      color: certificate.color ?? '',
      clarity: certificate.clarity ?? '',
      cut: certificate.cut ?? '',
      shape: certificate.shape ?? '',
      productSku: certificate.productSku ?? '',
    });
    this.formOpen = true;
    if (typeof window !== 'undefined') {
      window.scrollTo({ top: 0, behavior: 'smooth' });
    }
  }

  closeForm() {
    this.resetUpload();
    this.formOpen = false;
    this.editing = null;
    this.formError = '';
  }

  /** Drops the link to the product; saving then stores the certificate without one. */
  removeProductLink() {
    this.linkedProduct = null;
    this.certificateForm.controls.productSku.setValue('');
  }

  submit() {
    if (this.uploading) {
      this.formError = 'Wait for the file to finish uploading, then save.';
      return;
    }
    if (this.certificateForm.invalid) {
      this.certificateForm.markAllAsTouched();
      return;
    }
    const v = this.certificateForm.getRawValue();
    const sku = v.productSku.trim();
    const carat = v.carat == null || v.carat === ('' as unknown) ? null : Number(v.carat);

    const body: CertificateRequest = {
      lab: v.lab.trim(),
      reportNumber: v.reportNumber.trim(),
      dateIssued: v.dateIssued || null,
      productName: v.productName.trim() || null,
      carat,
      color: v.color.trim() || null,
      clarity: v.clarity.trim() || null,
      cut: v.cut.trim() || null,
      shape: v.shape.trim() || null,
      fileUrl: this.fileUrl,
      // A typed SKU names the product. A linked product that has no SKU cannot be
      // typed, so it is kept by its id until staff remove the link.
      productSku: sku || null,
      productId: !sku && this.linkedProduct && !this.linkedProduct.sku ? this.linkedProduct.id : null,
    };

    this.saving = true;
    this.formError = '';
    const request = this.editing
      ? this.certificateService.updateCertificate(this.editing.id, body)
      : this.certificateService.createCertificate(body);
    const wasEditing = !!this.editing;

    request.subscribe({
      next: (saved) => {
        this.saving = false;
        const what = `${saved?.lab || body.lab} report ${saved?.reportNumber || body.reportNumber}`;
        this.savedMessage = wasEditing ? `${what} updated.` : `${what} added to the register.`;
        this.closeForm();
        this.loadCertificates();
      },
      error: (err) => {
        console.error('Failed to save certificate', err);
        this.formError = err?.error?.message || err?.error?.detail || 'Failed to save the certificate.';
        this.saving = false;
      }
    });
  }

  // -------------------------------------------------------------------
  // File upload
  // -------------------------------------------------------------------

  onFileSelected(event: Event) {
    const input = event.target as HTMLInputElement;
    const file = input.files?.[0];
    // Clear the input so choosing the same file again (after an error) fires `change`.
    input.value = '';
    if (!file) return;

    this.uploadError = '';
    if (!FILE_TYPES.includes(file.type)) {
      this.uploadError = 'Choose a PDF, JPEG, PNG or WebP file.';
      return;
    }
    if (file.size > MAX_FILE_BYTES) {
      this.uploadError = 'The file is larger than 10 MB. Scan at a lower resolution or compress the PDF.';
      return;
    }

    this.uploadSub?.unsubscribe();
    this.uploading = true;
    this.uploadProgress = 0;
    this.uploadSub = this.certificateService.uploadFile(file).subscribe({
      next: (progress) => {
        if (progress.type === HttpEventType.UploadProgress) {
          this.uploadProgress = progress.total ? Math.round((100 * progress.loaded) / progress.total) : 0;
        } else if (progress.type === HttpEventType.Response) {
          this.uploading = false;
          const url = progress.body?.url;
          if (url) {
            this.fileUrl = url;
            this.uploadedName = file.name;
          } else {
            this.uploadError = progress.body?.error || 'The upload did not return a file address. Try again.';
          }
        }
      },
      error: (err) => {
        console.error('Failed to upload certificate file', err);
        this.uploading = false;
        this.uploadProgress = 0;
        this.uploadError = err?.status === 403
          ? 'Your role cannot upload files.'
          : err?.status === 413
            ? 'The server refused the file as too large.'
            : err?.error?.error || err?.error?.message || 'The upload failed. Check the connection and try again.';
      }
    });
  }

  cancelUpload() {
    this.resetUpload();
  }

  /** Removes the file from this certificate; nothing changes until the form is saved. */
  removeFile() {
    this.resetUpload();
    this.fileUrl = null;
  }

  private resetUpload() {
    this.uploadSub?.unsubscribe();
    this.uploadSub = null;
    this.uploading = false;
    this.uploadProgress = 0;
    this.uploadError = '';
    this.uploadedName = '';
  }

  // -------------------------------------------------------------------
  // Delete
  // -------------------------------------------------------------------

  askDelete(certificate: Certificate) {
    this.confirmDeleteId = certificate.id;
  }

  cancelDelete() {
    this.confirmDeleteId = null;
  }

  confirmDelete(certificate: Certificate) {
    this.deleting = true;
    this.error = '';
    this.certificateService.deleteCertificate(certificate.id).subscribe({
      next: () => {
        this.deleting = false;
        this.confirmDeleteId = null;
        if (this.editing?.id === certificate.id) {
          this.closeForm();
        }
        this.savedMessage = `${certificate.lab} report ${certificate.reportNumber} deleted.`;
        this.loadCertificates();
      },
      error: (err) => {
        console.error('Failed to delete certificate', err);
        this.error = err?.error?.message || 'Failed to delete the certificate.';
        this.deleting = false;
        this.confirmDeleteId = null;
      }
    });
  }
}
