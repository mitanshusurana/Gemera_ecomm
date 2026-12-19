"use client";

import { useState, useEffect } from 'react';
import { Plus, Download, Printer, Trash2, Calendar, Search, Filter, QrCode, Mail } from 'lucide-react';
import DataTable from '@/components/ui/DataTable';
import Badge from '@/components/ui/Badge';
import Modal from '@/components/ui/Modal';
import SalesInvoiceForm from '@/components/forms/SalesInvoiceForm';
import TaxInvoicePrint from '@/components/print/TaxInvoicePrint';
import EInvoicePanel, { eInvoiceBadge } from '@/components/einvoice/EInvoicePanel';
import PartySelect from '@/components/ui/PartySelect';
import { formatCurrency, errorText } from '@/lib/utils';
import { useQuickCreate } from '@/lib/quickCreate';
import { mailApi, ordersApi, OrderDocument } from '@/lib/api';
import EmailDialog from '@/components/mail/EmailDialog';
import { apiClient } from '@/lib/api';
import { financialYearStart, today } from '@/lib/fiscal';

export default function SalesPage() {
  const [isModalOpen, setIsModalOpen] = useState(false);
  const [salesData, setSalesData] = useState<any[]>([]);
  const [loading, setLoading] = useState(true);
  const [selectedPrintInvoice, setSelectedPrintInvoice] = useState<any | null>(null);
  // The invoice whose IRN / e-way bill panel is open.
  const [einvoiceFor, setEinvoiceFor] = useState<{ id: string; invoice_no: string } | null>(null);

  // Filters
  const [fromDate, setFromDate] = useState(financialYearStart());
  const [toDate, setToDate] = useState(today());
  const [selectedCustomerId, setSelectedCustomerId] = useState('');
  const [searchQuery, setSearchQuery] = useState('');

  const fetchSalesData = async () => {
    setLoading(true);
    try {
      let url = `/sales/invoices?from_date=${fromDate}&to_date=${toDate}&limit=1000`;
      if (selectedCustomerId) url += `&customer_id=${selectedCustomerId}`;
      const res = await apiClient.get(url);
      let list = Array.isArray(res.data) ? res.data : res.data?.invoices || [];
      
      if (searchQuery) {
        const q = searchQuery.toLowerCase();
        list = list.filter((inv: any) => 
          (inv.invoice_no && inv.invoice_no.toLowerCase().includes(q)) ||
          (inv.customer_name && inv.customer_name.toLowerCase().includes(q))
        );
      }

      setSalesData(list);
    } catch (error) {
      console.error('Error fetching sales data:', error);
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    fetchSalesData();
  }, [fromDate, toDate, selectedCustomerId, searchQuery]);

  // Header "+" → Sales invoice, and /sales?q=<invoice no> from the search box.
  useQuickCreate(() => { setFromOrder(null); setRecurringProfileId(null); setIsModalOpen(true); });
  // /sales?from_order=<id>: invoice a quote or a sales order.
  const [fromOrder, setFromOrder] = useState<OrderDocument | null>(null);
  const [recurringProfileId, setRecurringProfileId] = useState<string | null>(null);
  const [mailing, setMailing] = useState<any | null>(null);
  useEffect(() => {
    const id = new URLSearchParams(window.location.search).get('from_order');
    if (!id) return;
    setRecurringProfileId(new URLSearchParams(window.location.search).get('recurring'));
    ordersApi.get(id)
      .then((res) => { setFromOrder(res.data); setIsModalOpen(true); window.history.replaceState(null, '', '/sales'); })
      .catch(() => alert('Could not load the quote or order to invoice.'));
  }, []);
  useEffect(() => {
    const q = new URLSearchParams(window.location.search).get('q');
    if (q) setSearchQuery(q);
  }, []);
  // /sales?view_id=<invoice id>: the ledger and stock-register drill-down
  // (app/api/v1/vouchers.py SOURCE_DOCUMENTS) links here, as it does to
  // /purchases?view_id=. This page ignored the parameter, so following a sales
  // or credit-note posting back to its invoice opened the bare register.
  useEffect(() => {
    const viewId = new URLSearchParams(window.location.search).get('view_id');
    if (viewId) openPrint({ id: viewId });
  }, []);

  // The register row has no lines. Fetch the invoice proper before printing;
  // if that fails, print the row and let the component say the lines are
  // missing rather than invent one.
  const openPrint = async (item: any) => {
    try {
      const res = await apiClient.get(`/sales/invoices/${item.id}`);
      setSelectedPrintInvoice(res.data);
    } catch (err) {
      console.error('Invoice detail fetch failed; printing register row without lines', err);
      setSelectedPrintInvoice({ ...item, lines: null, lines_unavailable: true });
    }
  };

  const handleDeleteInvoice = async (invoiceNo: string) => {
    if (!confirm(`Are you sure you want to cancel and reverse invoice ${invoiceNo}? This will post a reversal journal entry.`)) {
      return;
    }
    try {
      await apiClient.delete(`/sales/invoices/by-no/${invoiceNo}`);
      alert(`Invoice ${invoiceNo} cancelled successfully.`);
      fetchSalesData();
    } catch (err: any) {
      console.error('Delete invoice error:', err);
      alert(errorText(err, 'Failed to cancel invoice'));
    }
  };

  const columns = [
    { header: 'Invoice No', accessorKey: 'invoice_no', cell: (item: any) => <span className="font-medium text-textPrimary">{item.invoice_no || item.invoice_number || item.id}</span> },
    { header: 'Date', accessorKey: 'invoice_date', cell: (item: any) => new Date(item.invoice_date || item.date || item.created_at).toLocaleDateString('en-IN') },
    { header: 'Customer', accessorKey: 'customer_name', cell: (item: any) => item.customer_name || item.customer || '—' },
    { header: 'Tax Amount', accessorKey: 'total_gst', cell: (item: any) => formatCurrency(item.total_gst || item.gst || item.tax_amount || 0) },
    { header: 'Total Amount', accessorKey: 'grand_total', cell: (item: any) => <span className="text-primary font-medium">{formatCurrency(item.grand_total || item.amount || item.total_amount || 0)}</span> },
    { header: 'Status', accessorKey: 'status', cell: (item: any) => {
      const status = item.payment_status === 'Paid' ? 'Paid' : (item.status || 'Posted');
      return (
        <Badge variant={status === 'Cancelled' ? 'danger' : status === 'Paid' ? 'success' : 'warning'}>
          {status}
        </Badge>
      );
    }},
    { header: 'e-Invoice', accessorKey: 'e_invoice_status', cell: (item: any) => (
      <div className="flex flex-col gap-1 items-start">
        {eInvoiceBadge(item.e_invoice_status, item.e_invoice_irn)}
        {item.eway_bill_no && <span className="text-[10px] font-mono text-textSecondary">EWB {item.eway_bill_no}</span>}
      </div>
    )},
    { header: 'Actions', accessorKey: 'actions', cell: (item: any) => (
      <div className="flex gap-2 items-center">
        <button
          onClick={(e) => { e.stopPropagation(); setEinvoiceFor({ id: item.id, invoice_no: item.invoice_no }); }}
          className="p-1 text-textSecondary hover:text-primary transition-colors"
          title="e-Invoice (IRN) and e-Way Bill"
        >
          <QrCode className="w-4 h-4" />
        </button>
        {item.status !== 'Cancelled' && (
          <button
            onClick={(e) => { e.stopPropagation(); setMailing(item); }}
            className="p-1 text-textSecondary hover:text-primary transition-colors"
            title="E-mail this invoice to the customer"
          >
            <Mail className="w-4 h-4" />
          </button>
        )}
        <button
          onClick={(e) => { e.stopPropagation(); openPrint(item); }}
          className="p-1 text-textSecondary hover:text-textPrimary transition-colors"
          title="Print Statutory Tax Invoice"
        >
          <Printer className="w-4 h-4" />
        </button>
        <button 
          onClick={(e) => { e.stopPropagation(); openPrint(item); }}
          className="p-1 text-textSecondary hover:text-textPrimary transition-colors" 
          title="Download Invoice"
        >
          <Download className="w-4 h-4" />
        </button>
        {item.status !== 'Cancelled' && (
          <button 
            onClick={(e) => { e.stopPropagation(); handleDeleteInvoice(item.invoice_no); }}
            className="p-1 text-textSecondary hover:text-danger transition-colors"
            title="Cancel / Delete Invoice"
          >
            <Trash2 className="w-4 h-4" />
          </button>
        )}
      </div>
    )}
  ];

  return (
    <div className="space-y-6">
      <div className="flex items-center justify-between">
        <div>
          <h1 className="text-3xl font-playfair font-bold text-textPrimary">Sales Register</h1>
          <p className="text-textSecondary mt-1">[CGST Rule 56(4)] Manage B2B and B2C sales invoices with date range filters.</p>
        </div>
        <button 
          onClick={() => setIsModalOpen(true)}
          className="flex items-center gap-2 px-4 py-2 bg-gold-gradient text-background font-semibold rounded-lg hover:opacity-90 transition-opacity"
        >
          <Plus className="w-4 h-4" /> New Invoice
        </button>
      </div>

      {/* Filter Bar */}
      <div className="glass-card p-4 grid grid-cols-1 md:grid-cols-4 gap-4 items-end">
        <div className="space-y-1">
          <label className="text-xs text-textSecondary font-medium flex items-center gap-1">
            <Calendar className="w-3.5 h-3.5 text-primary" /> From Date
          </label>
          <input 
            type="date" 
            value={fromDate}
            onChange={(e) => setFromDate(e.target.value)}
            className="w-full bg-background border border-border rounded-lg px-3 py-2 text-sm text-textPrimary focus:border-primary outline-none"
          />
        </div>

        <div className="space-y-1">
          <label className="text-xs text-textSecondary font-medium flex items-center gap-1">
            <Calendar className="w-3.5 h-3.5 text-primary" /> To Date
          </label>
          <input 
            type="date" 
            value={toDate}
            onChange={(e) => setToDate(e.target.value)}
            className="w-full bg-background border border-border rounded-lg px-3 py-2 text-sm text-textPrimary focus:border-primary outline-none"
          />
        </div>

        <div className="space-y-1">
          <label className="text-xs text-textSecondary font-medium flex items-center gap-1">
            <Filter className="w-3.5 h-3.5 text-primary" /> Customer Party
          </label>
          <PartySelect 
            partyType="Customer" 
            placeholder="All Customers"
            value={selectedCustomerId}
            onChange={(id) => setSelectedCustomerId(id)}
          />
        </div>

        <div className="space-y-1">
          <label className="text-xs text-textSecondary font-medium flex items-center gap-1">
            <Search className="w-3.5 h-3.5 text-primary" /> Search Invoice / Customer
          </label>
          <input 
            type="text" 
            placeholder="Type invoice no..."
            value={searchQuery}
            onChange={(e) => setSearchQuery(e.target.value)}
            onKeyUp={(e) => e.key === 'Enter' && fetchSalesData()}
            className="w-full bg-background border border-border rounded-lg px-3 py-2 text-sm text-textPrimary placeholder:text-textSecondary focus:border-primary outline-none"
          />
        </div>
      </div>

      <div className="glass-card p-6">
        {loading ? (
          <div className="animate-pulse flex flex-col space-y-4">
            <div className="h-10 bg-surface rounded w-full"></div>
            <div className="h-10 bg-surface rounded w-full"></div>
            <div className="h-10 bg-surface rounded w-full"></div>
          </div>
        ) : salesData.length === 0 ? (
          <div className="text-center py-12 text-textSecondary space-y-2">
            <p className="text-base font-semibold text-textPrimary">No sales invoices found for selected period</p>
            <p className="text-xs text-textSecondary">Try adjusting the date filters or click "New Invoice" to record a sale.</p>
          </div>
        ) : (
          <DataTable columns={columns} data={salesData} onRowClick={(item) => openPrint(item)} />
        )}
      </div>

      <EmailDialog
        subject={mailing ? `Invoice ${mailing.invoice_no}` : null}
        defaultTo={mailing?.customer_email}
        onClose={() => setMailing(null)}
        onSend={(body) => mailApi.invoice(mailing.id, body)}
      />

      <Modal 
        isOpen={isModalOpen} 
        onClose={() => setIsModalOpen(false)}
        title="Create Tax Invoice"
      >
        <SalesInvoiceForm fromOrder={fromOrder} recurringProfileId={recurringProfileId} onSuccess={() => { setIsModalOpen(false); setFromOrder(null); setRecurringProfileId(null); fetchSalesData(); }} />
      </Modal>

      {selectedPrintInvoice && (
        <TaxInvoicePrint
          invoice={selectedPrintInvoice}
          onClose={() => setSelectedPrintInvoice(null)}
        />
      )}

      {einvoiceFor && (
        <EInvoicePanel
          invoiceId={einvoiceFor.id}
          invoiceNo={einvoiceFor.invoice_no}
          onClose={() => setEinvoiceFor(null)}
          onChanged={fetchSalesData}
        />
      )}
    </div>
  );
}
