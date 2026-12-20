import axios from 'axios';

const API_URL = '/api/v1';

const api = axios.create({
  baseURL: API_URL,
  headers: {
    'Content-Type': 'application/json',
  },
});

export const apiClient = api;

api.interceptors.request.use((config) => {
  if (typeof window !== 'undefined') {
    const token = localStorage.getItem('caratloop_token');
    if (token) {
      config.headers.Authorization = `Bearer ${token}`;
    }
  }
  return config;
});

api.interceptors.response.use(
  (response) => response,
  (error) => {
    if (error.response?.status === 401) {
      if (typeof window !== 'undefined') {
        localStorage.removeItem('caratloop_token');
        localStorage.removeItem('caratloop_user');
        // Login lives at the app root; '/login' does not exist and 404s.
        window.location.href = '/';
      }
    }
    console.error('API Error:', error.response?.data?.message || error.message);
    return Promise.reject(error);
  }
);

// Party Master APIs
export const partiesApi = {
  list: (params?: { q?: string; type?: string; limit?: number }) => apiClient.get('/parties', { params }),
  getById: (id: string) => apiClient.get(`/parties/${id}`),
  create: (data: any) => apiClient.post('/parties', data),
  update: (id: string, data: any) => apiClient.patch(`/parties/${id}`, data),
  fetchByGstin: (gstin: string) => apiClient.get(`/parties/gstin/${gstin}`),
};

// Ledger APIs  
export const ledgerApi = {
  getPartyLedger: (partyId: string, params: any) => apiClient.get(`/ledger/party/${partyId}`, { params }),
  getReceivables: (params: any) => apiClient.get('/ledger/outstanding/receivables', { params }),
  getPayables: (params: any) => apiClient.get('/ledger/outstanding/payables', { params }),
};

// Voucher APIs
export const vouchersApi = {
  createReceipt: (data: any) => apiClient.post('/vouchers/receipt', data),
  createPayment: (data: any) => apiClient.post('/vouchers/payment', data),
  createContra: (data: any) => apiClient.post('/vouchers/contra', data),
  createJournal: (data: any) => apiClient.post('/vouchers/journal', data),
  createCreditNote: (data: any) => apiClient.post('/vouchers/credit-note', data),
  createDebitNote: (data: any) => apiClient.post('/vouchers/debit-note', data),
  list: (params: any) => apiClient.get('/vouchers', { params }),
  /** One voucher with its lines and source document; `id` is the numeric journal id or the entry UUID. */
  get: (id: string | number) => apiClient.get(`/vouchers/${id}`),
};

// Reports that the accounting screens reconcile against
export const reportsApi = {
  reconciliation: (asOfDate?: string) => apiClient.get('/reports/reconciliation', { params: asOfDate ? { as_of_date: asOfDate } : {} }),
  outstandingAging: (params: { as_of_date?: string; party_type?: string }) => apiClient.get('/reports/outstanding-aging', { params }),
};

// Business overview, analysis reports and global search (app/api/v1/insights.py)
export interface Dues { total: number; current: number; overdue: number; open_count: number; overdue_count: number }
export interface BusinessOverview {
  as_of: string;
  fy_start: string;
  receivables: Dues;
  payables: Dues;
  cash_bank: { total: number; accounts: { id: string; code: string; name: string; account_type: string; balance: number }[] };
  cash_flow: { opening: number; incoming: number; outgoing: number; closing: number; months: { name: string; month: string; incoming: number; outgoing: number }[] };
  income_expense: { income: number; expenses: number; net: number };
  top_expenses: { total: number; rows: { account_id: string; code: string; name: string; group_name: string; amount: number }[] };
}
export type AnalysisReport = 'sales_by_customer' | 'sales_by_item' | 'sales_by_salesperson' | 'purchases_by_vendor' | 'purchases_by_item' | 'expenses_by_account';
export interface SearchHit { kind: string; id: string; title: string; subtitle: string; href: string; voucher_id?: number }
export const insightsApi = {
  overview: () => apiClient.get<BusinessOverview>('/reports/business-overview'),
  analysis: (report: AnalysisReport, from_date: string, to_date: string) =>
    apiClient.get('/reports/analysis', { params: { report, from_date, to_date } }),
  search: (q: string) => apiClient.get<{ q: string; results: SearchHit[] }>('/search', { params: { q } }),
  cashFlowStatement: (from_date: string, to_date: string) => apiClient.get('/reports/cash-flow-statement', { params: { from_date, to_date } }),
  gstAnnualSummary: (fy_start_year: number) => apiClient.get('/reports/gst-annual-summary', { params: { fy_start_year } }),
};

// Expenses: a running cost paid from cash or bank (app/api/v1/expenses.py)
export interface Expense {
  id: string; expense_no: string; expense_date: string; amount: number; status: 'Posted' | 'Reversed';
  reference_no?: string | null; notes?: string | null;
  expense_account_id: string; expense_account_code: string; expense_account_name: string;
  paid_through_account_id: string; paid_through_name: string;
  vendor_id?: string | null; vendor_name?: string | null;
  journal_entry_id: number; voucher_no: string;
}
export const expensesApi = {
  list: (params: { from_date?: string; to_date?: string; expense_account_id?: string }) =>
    apiClient.get<{ expenses: Expense[]; total: number }>('/expenses', { params }),
  create: (data: {
    expense_date: string; expense_account_id: string; paid_through_account_id: string; amount: number;
    vendor_id?: string; reference_no?: string; notes?: string;
  }) => apiClient.post('/expenses', data),
  reverse: (id: string, reason: string) => apiClient.post(`/expenses/${id}/reverse`, { reason }),
};

// Quotes, sales orders and purchase orders (app/api/v1/orders.py)
export type OrderDocType = 'Quote' | 'SalesOrder' | 'PurchaseOrder';
export interface OrderDocumentLine {
  sequence_no: number; material_id?: string | null; material_code?: string | null; material_name?: string | null; category?: string | null;
  description?: string | null; hsn_sac_code?: string | null; quantity: number; net_weight?: number | null;
  material_value: number; making_charges: number; discount_pct: number; material_gst_rate: number; making_gst_rate: number;
  taxable: number; gst_amount: number; line_total: number;
}
export interface OrderDocument {
  id: string; doc_type: OrderDocType; doc_no: string; doc_date: string; valid_until?: string | null;
  party_id: string; party_name: string; party_gstin?: string | null; party_state_code?: string | null;
  party_phone?: string | null; party_email?: string | null;
  reference_no?: string | null; notes?: string | null; terms?: string | null;
  subtotal: number; discount_total: number; gst_total: number; grand_total: number;
  status: 'Open' | 'Accepted' | 'Declined' | 'Converted' | 'Cancelled'; converted_to?: string | null; source_doc_id?: string | null;
  lines?: OrderDocumentLine[];
}
export const ordersApi = {
  list: (params: { doc_type: OrderDocType; from_date?: string; to_date?: string; status?: string }) =>
    apiClient.get<{ documents: OrderDocument[]; open_value: number }>('/orders', { params }),
  get: (id: string) => apiClient.get<OrderDocument>(`/orders/${id}`),
  create: (data: any) => apiClient.post('/orders', data),
  setStatus: (id: string, status: string) => apiClient.post(`/orders/${id}/status`, { status }),
  toSalesOrder: (id: string) => apiClient.post(`/orders/${id}/to-sales-order`),
  markConverted: (id: string, converted_to: string) => apiClient.post(`/orders/${id}/mark-converted`, { converted_to }),
};

// Recurring documents (app/api/v1/recurring.py)
export interface RecurringProfile {
  id: string; kind: 'Expense' | 'PurchaseBill' | 'SalesInvoice'; name: string; frequency: string; every_n: number;
  start_date: string; end_date?: string | null; next_run_date: string; periods_done: number; auto_post: boolean; amount: number;
  template: Record<string, any>; status: 'Active' | 'Paused' | 'Ended'; last_document_no?: string | null; last_error?: string | null; is_due: boolean;
}
export const recurringApi = {
  list: () => apiClient.get<{ profiles: RecurringProfile[]; due: number }>('/recurring'),
  create: (data: any) => apiClient.post('/recurring', data),
  setStatus: (id: string, status: string) => apiClient.post(`/recurring/${id}/status`, { status }),
  advance: (id: string, document_no?: string) => apiClient.post(`/recurring/${id}/advance`, { document_no }),
  runDue: () => apiClient.post('/recurring/run-due'),
};

// E-mailing documents (app/api/v1/mail.py)
export interface OverdueCustomer {
  party_id: string; party_name: string; email?: string | null; can_email: boolean; total: number; invoice_count: number; oldest_days: number;
  invoices: { invoice_no: string; due_date: string; days_overdue: number; balance: number }[];
}
type MailBody = { to?: string; cc?: string; message?: string };
export const mailApi = {
  status: () => apiClient.get<{ configured: boolean; from: string | null }>('/mail/status'),
  invoice: (invoiceId: string, body: MailBody) => apiClient.post(`/mail/invoice/${invoiceId}`, body),
  order: (docId: string, body: MailBody) => apiClient.post(`/mail/order/${docId}`, body),
  statement: (partyId: string, body: MailBody) => apiClient.post(`/mail/statement/${partyId}`, body),
  overdue: () => apiClient.get<{ configured: boolean; customers: OverdueCustomer[]; total: number }>('/mail/overdue'),
  reminders: (body: { party_ids?: string[]; message?: string }) =>
    apiClient.post<{ sent: string[]; failed: string[]; no_email: string[] }>('/mail/reminders', body),
  log: () => apiClient.get<{ log: any[] }>('/mail/log'),
};

// Lock date, budgets, bank rules (app/api/v1/controls.py)
export interface BudgetRow {
  account_id: string; code: string; name: string; group_name: string; nature: 'Income' | 'Expenses';
  budget: number; actual: number; variance: number; favourable: boolean; used_pct: number | null;
}
export interface BankRule {
  id: string; name: string; match_text: string; direction: 'Any' | 'Debit' | 'Credit';
  account_id?: string | null; account_name?: string | null; party_id?: string | null; party_name?: string | null; priority: number; is_active: boolean;
}
export const controlsApi = {
  getLockDate: () => apiClient.get<{ locked_until: string | null }>('/controls/lock-date'),
  setLockDate: (locked_until: string | null, reason?: string) => apiClient.put('/controls/lock-date', { locked_until, reason: reason || 'Books lock date changed' }),
  getBudgets: (fiscal_year_id?: string) => apiClient.get<any>('/controls/budgets', { params: fiscal_year_id ? { fiscal_year_id } : {} }),
  saveBudgets: (items: { account_id: string; amount: number }[]) => apiClient.put('/controls/budgets', { items }),
  getBankRules: () => apiClient.get<{ rules: BankRule[] }>('/controls/bank-rules'),
  matchBankRule: (description: string, direction: 'Debit' | 'Credit') =>
    apiClient.get<{ rule: BankRule | null }>('/controls/bank-rules/match', { params: { description, direction } }),
  createBankRule: (data: any) => apiClient.post('/controls/bank-rules', data),
  setBankRuleActive: (id: string, active: boolean) => apiClient.post(`/controls/bank-rules/${id}/active`, null, { params: { active } }),
};

// Banking APIs
export const bankingApi = {
  getAccounts: () => apiClient.get('/banking/accounts'),
  importStatement: (formData: FormData) => apiClient.post('/banking/statement/import', formData, { headers: { 'Content-Type': 'multipart/form-data' } }),
  getReconciliation: (params: any) => apiClient.get('/banking/reconciliation', { params }),
  /** One statement line against one book line (`book_entry_id`) or several (`book_entry_ids`, amounts must add up). */
  matchEntries: (data: { book_entry_id?: string | number; book_entry_ids?: (string | number)[]; bank_entry_id: string }) =>
    apiClient.post('/banking/reconciliation/match', data),
  unmatchEntries: (data: { match_id?: string; bank_entry_id?: string }) => apiClient.post('/banking/reconciliation/unmatch', data),
  getBrsReport: (params: any) => apiClient.get('/banking/reconciliation/report', { params }),
  /** Statement lines and book lines that agree on amount within a few days. */
  getSuggestions: (params: any) => apiClient.get('/banking/reconciliation/suggestions', { params }),
  /** Post a Receipt/Payment for an unreconciled statement line and match it in one go. */
  bookStatementLine: (lineId: string, data: any) => apiClient.post(`/banking/statement/${lineId}/book`, data),
};

// Fiscal years: period lock and year-end closing (owner/admin for mutations)
export interface FiscalYear {
  id: string;
  year_label: string;
  start_date: string;
  end_date: string;
  is_active: boolean;
  is_locked: boolean;
  is_closed: boolean;
  locked_at: string | null;
  locked_by_name: string | null;
  closed_at: string | null;
  closed_by_name: string | null;
  closing_journal_entry_id: number | null;
  opening_journal_entry_id: number | null;
  entry_count: number;
}

export interface ClosingPreviewAccount {
  id: string;
  code: string;
  name: string;
  nature: string;
  debits: string | number;
  credits: string | number;
  balance: string | number;
}

export interface ClosingPreview {
  fiscal_year: { id: string; year_label: string; start_date: string; end_date: string; is_locked: boolean; is_closed: boolean };
  income_accounts: ClosingPreviewAccount[];
  expense_accounts: ClosingPreviewAccount[];
  total_income: string | number;
  total_expenses: string | number;
  net_profit: string | number;
  retained_earnings: { id: string; code: string; name: string; balance_before: string | number; balance_after: string | number };
  carried_forward: { id: string; code: string; name: string; nature: string; balance_dr: string | number }[];
  opening_difference: string | number;
  next_year: { start_date: string; end_date: string; year_label: string; exists: boolean; id: string | null };
}

export const fiscalYearsApi = {
  list: () => apiClient.get<{ fiscal_years: FiscalYear[] }>('/fiscal-years'),
  create: (data: { year_label: string; start_date: string; end_date: string; reason?: string }) =>
    apiClient.post('/fiscal-years', data),
  activate: (id: string) => apiClient.post(`/fiscal-years/${id}/activate`, { reason: 'Fiscal year activated' }),
  lock: (id: string) => apiClient.post(`/fiscal-years/${id}/lock`, { reason: 'Fiscal year locked' }),
  unlock: (id: string) => apiClient.post(`/fiscal-years/${id}/unlock`, { reason: 'Fiscal year unlocked' }),
  closingPreview: (id: string) => apiClient.get<ClosingPreview>(`/fiscal-years/${id}/closing-preview`),
  close: (id: string) => apiClient.post(`/fiscal-years/${id}/close`, { reason: 'Year-end closing' }),
};

// GSTR-2B import and reconciliation against the ITC register
export const gstr2bApi = {
  import: (file: File, period?: string) => {
    const fd = new FormData();
    fd.append('file', file);
    if (period) fd.append('period', period);
    return apiClient.post('/gst/gstr2b/import', fd, { headers: { 'Content-Type': 'multipart/form-data' } });
  },
  reconcile: (period: string) => apiClient.post(`/gst/gstr2b/reconcile?period=${encodeURIComponent(period)}`),
  summary: (period: string) => apiClient.get('/gst/gstr2b/summary', { params: { period } }),
  /** One 2B row with the party matched by GSTIN and the GST rate its amounts imply. */
  getEntry: (entryId: number) => apiClient.get(`/gst/gstr2b/entries/${entryId}`),
};

// Books APIs
export const booksApi = {
  getDayBook: (params: any) => apiClient.get('/books/daybook', { params }),
  getCashBook: (params: any) => apiClient.get('/books/cashbook', { params }),
  getBankBook: (params: any) => apiClient.get('/books/bankbook', { params }),
};

// Purchase APIs
export const purchasesApi = {
  list: (params?: any) => apiClient.get('/purchases/invoices', { params }),
  create: (data: any) => apiClient.post('/purchases/invoices', data),
  getById: (id: string) => apiClient.get(`/purchases/invoices/${id}`),
};

// Stored bill scans. A document keeps the `url` the upload answers with
// (today: a purchase bill's attachment_url).
export interface StoredAttachment {
  id: string;
  file_name: string;
  content_type: string;
  size_bytes: number;
  url: string;
}
export const ATTACHMENT_MAX_BYTES = 5 * 1024 * 1024;
export const ATTACHMENT_TYPES = ['application/pdf', 'image/jpeg', 'image/png', 'image/webp'];
const ATTACHMENT_URL = /^\/api\/v1\/attachments\/([0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12})$/i;
// The id in a stored attachment URL, or null. Bills saved before files were
// kept carry an invented '/uploads/...' path with nothing behind it; that and
// any other text mean "no scan stored" and must not be linked.
export const attachmentId = (url: unknown): string | null => {
  const m = ATTACHMENT_URL.exec(typeof url === 'string' ? url.trim() : '');
  return m ? m[1] : null;
};
export const attachmentsApi = {
  // The request body is the file itself, not a form; `contentType` is what the
  // server compares with the file's own leading bytes.
  upload: (file: Blob, fileName: string, contentType: string) =>
    apiClient.post<StoredAttachment>('/attachments', file, {
      params: { file_name: fileName },
      headers: { 'Content-Type': contentType },
    }),
  // As a blob: the file needs the Authorization header, which a plain link
  // or <img src> would not send.
  download: (id: string) => apiClient.get<Blob>(`/attachments/${id}`, { responseType: 'blob' }),
};

// GST Export APIs
export const gstExportApi = {
  gstr1Json: (period: string) => apiClient.get('/gst/export/gstr1-json', { params: { period }, responseType: 'blob' }),
  gstr3bJson: (period: string) => apiClient.get('/gst/export/gstr3b-json', { params: { period }, responseType: 'blob' }),
  gstr1Excel: (period: string) => apiClient.get('/gst/export/gstr1-excel', { params: { period }, responseType: 'blob' }),
};

// Inventory item search
export const itemsApi = {
  search: (q: string) => apiClient.get('/inventory/items/search', { params: { q, limit: 20 } }),
  getById: (id: string) => apiClient.get(`/inventory/items/${id}`),
  create: (data: any) => apiClient.post('/inventory/items', data),
};

// e-Invoice (IRN) and e-Way Bill through the configured GSP. All under /gst.
export interface EwayBillPayload {
  transporter_id?: string;
  transporter_name?: string;
  transport_mode: '1' | '2' | '3' | '4';
  vehicle_no?: string;
  vehicle_type?: 'R' | 'O';
  distance_km: number;
  document_no?: string;
  document_date?: string; // DD/MM/YYYY
}
export const einvoiceApi = {
  // Stored IRN details plus the payload preview and validation errors.
  get: (invoiceId: string) => apiClient.get(`/gst/einvoice/${invoiceId}`),
  generate: (invoiceId: string) => apiClient.post(`/gst/einvoice/${invoiceId}/generate`),
  cancel: (invoiceId: string, data: { reason_code: string; remarks: string }) =>
    apiClient.post(`/gst/einvoice/${invoiceId}/cancel`, data),
  generateEwayBill: (invoiceId: string, data: EwayBillPayload) => apiClient.post(`/gst/eway-bill/${invoiceId}`, data),
  cancelEwayBill: (invoiceId: string, data: { reason_code: string; remarks?: string }) =>
    apiClient.post(`/gst/eway-bill/${invoiceId}/cancel`, data),
  // Credit notes (Typ CRN): addressed by the note's journal entry id or UUID.
  getCreditNote: (journalEntryId: string | number) => apiClient.get(`/gst/einvoice/credit-notes/${journalEntryId}`),
  generateCreditNote: (journalEntryId: string | number) =>
    apiClient.post(`/gst/einvoice/credit-notes/${journalEntryId}/generate`),
  cancelCreditNote: (journalEntryId: string | number, data: { reason_code: string; remarks: string }) =>
    apiClient.post(`/gst/einvoice/credit-notes/${journalEntryId}/cancel`, data),
};

// Approval memos (jangad): goods out on approval, returned or invoiced later
export const approvalMemosApi = {
  list: (params?: { status?: string; party_id?: string; overdue?: boolean; limit?: number; offset?: number }) =>
    apiClient.get('/approval-memos', { params }),
  aging: (params?: { as_of?: string }) => apiClient.get('/approval-memos/aging', { params }),
  getById: (id: string) => apiClient.get(`/approval-memos/${id}`),
  create: (data: any) => apiClient.post('/approval-memos', data),
  returnGoods: (id: string, data: any) => apiClient.post(`/approval-memos/${id}/return`, data),
  convert: (id: string, data: any) => apiClient.post(`/approval-memos/${id}/convert`, data),
  cancel: (id: string, data: any) => apiClient.post(`/approval-memos/${id}/cancel`, data),
};

// Users (owner/admin) and the signed-in user's own password
export interface ErpUser {
  id: string;
  company_id: string;
  full_name: string;
  email: string;
  phone: string | null;
  role: string;
  department: string | null;
  employee_code: string | null;
  is_active: boolean;
  last_login_at: string | null;
  created_at: string | null;
}

export interface CreateUserPayload {
  full_name: string;
  email: string;
  phone?: string | null;
  role: string;
  department?: string | null;
  employee_code?: string | null;
  password: string;
}

export interface UpdateUserPayload {
  full_name?: string;
  phone?: string | null;
  role?: string;
  department?: string | null;
  employee_code?: string | null;
  is_active?: boolean;
}

export const usersApi = {
  list: () => apiClient.get<{ data: ErpUser[] }>('/users'),
  create: (data: CreateUserPayload) => apiClient.post<ErpUser>('/users', data),
  update: (id: string, data: UpdateUserPayload) => apiClient.patch<ErpUser>(`/users/${id}`, data),
  resetPassword: (id: string, new_password: string) =>
    apiClient.post(`/users/${id}/reset-password`, { new_password }),
};

export const authApi = {
  me: () => apiClient.get('/auth/me'),
  changePassword: (current_password: string, new_password: string) =>
    apiClient.post('/auth/change-password', { current_password, new_password }),
};

// Company master (Settings > Company). GET for anyone signed in; PATCH is
// owner/admin. Only the fields sent are written; a GSTIN change re-derives
// the state and must agree with the PAN.
export interface CompanyPatch {
  name?: string | null;
  legal_name?: string | null;
  trade_name?: string | null;
  gstin?: string | null;
  pan?: string | null;
  cin?: string | null;
  tan?: string | null;
  msme_reg_no?: string | null;
  address_line1?: string | null;
  address_line2?: string | null;
  city?: string | null;
  state_code?: string | null;
  pincode?: string | null;
  phone?: string | null;
  email?: string | null;
  website?: string | null;
  logo_url?: string | null;
  fiscal_year_start?: number | null;
  base_currency?: string | null;
  bank_name?: string | null;
  bank_branch?: string | null;
  bank_account_no?: string | null;
  bank_ifsc?: string | null;
  reason?: string;
}

export const companyApi = {
  get: () => apiClient.get('/company'),
  update: (data: CompanyPatch) => apiClient.patch('/company', data),
};

// Bank and cash ledgers (Settings > Bank & Cash). The default bank is what
// the tax invoice prints and the storefront bridge settles into.
export interface BankAccount {
  id: string;
  code: string;
  name: string;
  account_type: 'Bank' | 'Cash';
  currency: string;
  normal_balance: 'D' | 'C';
  is_active: boolean;
  is_default_bank: boolean;
  is_system: boolean;
  description: string | null;
  bank_name: string | null;
  bank_branch: string | null;
  bank_account_no: string | null;
  bank_ifsc: string | null;
  upi_id: string | null;
  opening_balance: string | number;
  opening_balance_type: 'D' | 'C' | null;
  group_code: string;
  group_name: string;
  total_dr: string | number;
  total_cr: string | number;
  posting_count: number;
  balance_signed: string | number;
  balance_abs: string | number;
  balance_side: string;
  current_balance: string | number;
  has_details: boolean;
}

export interface CreateBankAccountPayload {
  name: string;
  account_type?: 'Bank' | 'Cash';
  bank_name?: string | null;
  bank_branch?: string | null;
  bank_account_no?: string | null;
  bank_ifsc?: string | null;
  upi_id?: string | null;
  description?: string | null;
  opening_balance?: number | string | null;
  opening_date?: string | null;
  is_default_bank?: boolean;
  reason?: string;
}

export interface UpdateBankAccountPayload {
  name?: string;
  bank_name?: string | null;
  bank_branch?: string | null;
  bank_account_no?: string | null;
  bank_ifsc?: string | null;
  upi_id?: string | null;
  description?: string | null;
  is_active?: boolean;
  is_default_bank?: boolean;
  reason?: string;
}

export const bankAccountsApi = {
  list: (include_inactive = false) =>
    apiClient.get<{ accounts: BankAccount[]; default_bank_account_id: string | null; account_types: string[] }>(
      '/accounting/bank-accounts',
      { params: { include_inactive } },
    ),
  create: (data: CreateBankAccountPayload) => apiClient.post<BankAccount>('/accounting/bank-accounts', data),
  update: (id: string, data: UpdateBankAccountPayload) =>
    apiClient.patch<BankAccount>(`/accounting/bank-accounts/${id}`, data),
  makeDefault: (id: string) =>
    apiClient.post<BankAccount>(`/accounting/bank-accounts/${id}/make-default`, { reason: 'Default bank account changed' }),
};

// Read-only view of the deployment configuration (owner/admin). Secrets are
// reduced to booleans server-side; nothing here can be edited from the UI.
export const settingsApi = {
  runtime: () => apiClient.get('/settings/runtime'),
};

export default api;

// Loose gemstone lots and parcels (carats move through the stock ledger)
export interface LotRow {
  id: string;
  lot_no: string | null;
  material_id: string;
  material_code: string;
  material_name: string;
  material_category?: string | null;
  uom?: string | null;
  carat_weight: string | number;
  balance_carats: string | number;
  piece_count: number | null;
  sieve_size: string | null;
  shape: string | null;
  colour: string | null;
  clarity: string | null;
  origin: string | null;
  treatment: string | null;
  cost_per_carat: string | number | null;
  parent_lot_id: string | null;
  parent_lot_no?: string | null;
  merged_into_lot_id: string | null;
  status: 'Open' | 'Split' | 'Merged' | 'Sold' | 'Closed';
  location_id: string | null;
  location_code?: string | null;
  location_name?: string | null;
  certificate_no?: string | null;
  children_count: number;
  created_at?: string;
}

export const lotsApi = {
  list: (params?: { material_id?: string; status?: string; parent_lot_id?: string; q?: string; open_only?: boolean; limit?: number; offset?: number }) =>
    apiClient.get<{ lots: LotRow[] }>('/lots', { params }),
  getById: (id: string) => apiClient.get(`/lots/${id}`),
  create: (data: any) => apiClient.post('/lots', data),
  split: (id: string, data: { children: any[]; reason?: string }) => apiClient.post(`/lots/${id}/split`, data),
  merge: (data: { lot_ids: string[]; lot_no?: string; reason?: string }) => apiClient.post('/lots/merge', data),
  adjust: (id: string, data: { carat_weight: number | string; reason: string }) => apiClient.post(`/lots/${id}/adjust`, data),
};

// Stock locations, per-location balances and transfers between them
export interface StockLocation {
  id: string;
  code: string;
  name: string;
  location_type: string;
  address: string | null;
  is_active: boolean;
  is_default: boolean;
  materials_moved?: number;
  stock_value?: string | number;
}

export const locationsApi = {
  list: (include_inactive = false) =>
    apiClient.get<{ locations: StockLocation[]; location_types: string[] }>('/stock-locations', { params: { include_inactive } }),
  create: (data: any) => apiClient.post('/stock-locations', data),
  update: (id: string, data: any) => apiClient.patch(`/stock-locations/${id}`, data),
  balances: (params?: { location_id?: string; material_id?: string; as_of_date?: string; include_zero?: boolean }) =>
    apiClient.get('/stock-locations/balances', { params }),
  transfers: (params?: { from_date?: string; to_date?: string; location_id?: string; limit?: number; offset?: number }) =>
    apiClient.get('/stock-locations/transfers', { params }),
  getTransfer: (transferNo: string) => apiClient.get(`/stock-locations/transfers/${transferNo}`),
  transfer: (data: any) => apiClient.post('/stock-locations/transfers', data),
};

// Job work (karigar challans, receipts, ITC-04, deemed supply) — CGST s.143
export const jobWorkApi = {
  listChallans: (params?: { status?: string; job_worker_id?: string; limit?: number; offset?: number }) =>
    apiClient.get('/job-work/challans', { params }),
  getChallan: (id: string) => apiClient.get(`/job-work/challans/${id}`),
  createChallan: (data: any) => apiClient.post('/job-work/challans', data),
  receive: (id: string, data: any) => apiClient.post(`/job-work/challans/${id}/receive`, data),
  deemSupply: (id: string, data: { invoice_date?: string; place_of_supply?: string; reason?: string }) =>
    apiClient.post(`/job-work/challans/${id}/deem-supply`, data),
  overdue: (params?: { as_of?: string }) => apiClient.get('/job-work/overdue', { params }),
  itc04: (params: { from_date: string; to_date: string }) => apiClient.get('/job-work/itc-04', { params }),
  receipts: (params?: { job_worker_id?: string; from_date?: string; to_date?: string; limit?: number; offset?: number }) =>
    apiClient.get('/job-work/receipts', { params }),
  karigarStatement: (partyId: string, params?: { from_date?: string; to_date?: string }) =>
    apiClient.get(`/job-work/karigars/${partyId}/statement`, { params }),
};

// Production: bills of materials and BOM-driven orders
export interface BomLinePayload {
  material_id: string;
  quantity_per_unit: number | string;
  standard_loss_pct?: number | string;
  loss_type?: string | null;
  notes?: string | null;
}
export interface BomPayload {
  name: string;
  output_material_id: string;
  output_quantity?: number | string;
  product_id?: string | null;
  product_type?: string;
  bom_version?: string;
  effective_from?: string | null;
  effective_to?: string | null;
  is_active?: boolean;
  remarks?: string | null;
  lines: BomLinePayload[];
  reason?: string;
}
export const productionApi = {
  listOrders: (params?: { status?: string; month_year?: string; limit?: number; offset?: number }) =>
    apiClient.get('/production/orders', { params }),
  getOrder: (id: string) => apiClient.get(`/production/orders/${id}`),
  createOrder: (data: any) => apiClient.post('/production/orders', data),
  completeOrder: (id: string, data: any) => apiClient.post(`/production/orders/${id}/complete`, data),
  listBoms: (params?: { active_only?: boolean; limit?: number; offset?: number }) =>
    apiClient.get('/production/boms', { params }),
  getBom: (id: string, output_quantity?: number | string) =>
    apiClient.get(`/production/boms/${id}`, { params: output_quantity ? { output_quantity } : undefined }),
  createBom: (data: BomPayload) => apiClient.post('/production/boms', data),
  updateBom: (id: string, data: BomPayload) => apiClient.put(`/production/boms/${id}`, data),
};
