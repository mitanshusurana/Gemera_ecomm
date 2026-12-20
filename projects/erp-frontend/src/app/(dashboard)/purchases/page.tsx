'use client';

import { useState, useEffect, useRef } from 'react';
import { useQuickCreate } from '@/lib/quickCreate';
import { ordersApi, recurringApi } from '@/lib/api';
import { Plus, Download, FileText, Trash2, X, Printer, Eye, Edit3, MapPin, Calculator, Upload, CheckCircle2, FileImage, AlertCircle, Search, Calendar, Copy } from 'lucide-react';
import Badge from '@/components/ui/Badge';
import PartySelect from '@/components/ui/PartySelect';
import ItemSelect, { StockItem } from '@/components/ui/ItemSelect';
import { formatCurrency, errorText } from '@/lib/utils';
import { apiClient, gstr2bApi, attachmentsApi, attachmentId, ATTACHMENT_MAX_BYTES, ATTACHMENT_TYPES } from '@/lib/api';
import { financialYearStart, today } from '@/lib/fiscal';
import { useCompany, stateLabel, addressLine } from '@/lib/company';

interface LineItem {
  id: number;
  material_id: string;
  description: string;
  hsn_code: string;
  unit: string;
  gst_rate: number;
  quantity: number;
  gross_weight: number;
  net_weight: number;
  purity: number;
  rate: number;
  making_charges: number;
  is_service?: boolean;
}

const INDIAN_STATES = [
  { code: '01', name: '01 - Jammu & Kashmir' },
  { code: '02', name: '02 - Himachal Pradesh' },
  { code: '03', name: '03 - Punjab' },
  { code: '04', name: '04 - Chandigarh' },
  { code: '05', name: '05 - Uttarakhand' },
  { code: '06', name: '06 - Haryana' },
  { code: '07', name: '07 - Delhi' },
  { code: '08', name: '08 - Rajasthan' },
  { code: '09', name: '09 - Uttar Pradesh' },
  { code: '10', name: '10 - Bihar' },
  { code: '11', name: '11 - Sikkim' },
  { code: '12', name: '12 - Arunachal Pradesh' },
  { code: '13', name: '13 - Nagaland' },
  { code: '14', name: '14 - Manipur' },
  { code: '15', name: '15 - Mizoram' },
  { code: '16', name: '16 - Tripura' },
  { code: '17', name: '17 - Meghalaya' },
  { code: '18', name: '18 - Assam' },
  { code: '19', name: '19 - West Bengal' },
  { code: '20', name: '20 - Jharkhand' },
  { code: '21', name: '21 - Odisha' },
  { code: '22', name: '22 - Chhattisgarh' },
  { code: '23', name: '23 - Madhya Pradesh' },
  { code: '24', name: '24 - Gujarat' },
  { code: '25', name: '25 - Daman & Diu' },
  { code: '26', name: '26 - Dadra & Nagar Haveli' },
  { code: '27', name: '27 - Maharashtra' },
  { code: '29', name: '29 - Karnataka' },
  { code: '30', name: '30 - Goa' },
  { code: '31', name: '31 - Lakshadweep' },
  { code: '32', name: '32 - Kerala' },
  { code: '33', name: '33 - Tamil Nadu' },
  { code: '34', name: '34 - Puducherry' },
  { code: '35', name: '35 - Andaman & Nicobar Islands' },
  { code: '36', name: '36 - Telangana' },
  { code: '37', name: '37 - Andhra Pradesh' },
  { code: '38', name: '38 - Ladakh' }
];

export default function PurchasesPage() {
  // Seller identity for the printed voucher, from the company master.
  const { company } = useCompany();
  const [fromDate, setFromDate] = useState(financialYearStart());
  const [toDate, setToDate] = useState(today());
  const [selectedSupplierId, setSelectedSupplierId] = useState('');
  const [searchQuery, setSearchQuery] = useState('');

  const [isDrawerOpen, setIsDrawerOpen] = useState(false);
  const [editingInvoiceId, setEditingInvoiceId] = useState<string | null>(null);

  const [invoices, setInvoices] = useState<any[]>([]);
  const [loading, setLoading] = useState(false);
  const [submitting, setSubmitting] = useState(false);

  // Detailed Print View Modal State
  const [selectedInvoice, setSelectedInvoice] = useState<any>(null);
  const [isViewModalOpen, setIsViewModalOpen] = useState(false);

  // Form State
  const [supplierId, setSupplierId] = useState('');
  const [selectedSupplierObj, setSelectedSupplierObj] = useState<any>(null);
  const [supplierInvoiceNo, setSupplierInvoiceNo] = useState('');
  const [vendorInvoiceDate, setVendorInvoiceDate] = useState(today());
  const [invoiceDate, setInvoiceDate] = useState(today());
  const [isRcm, setIsRcm] = useState(false);
  const [placeOfSupply, setPlaceOfSupply] = useState('08');
  // The bill scan: attachmentUrl is the stored file's URL as answered by
  // POST /attachments ('' = none). The file is uploaded when it is picked, so
  // by the time the bill is saved the scan is already on the server.
  const [attachmentUrl, setAttachmentUrl] = useState('');
  const [scanName, setScanName] = useState('');
  const [scanUploading, setScanUploading] = useState(false);
  const [scanError, setScanError] = useState('');
  const [openingScanId, setOpeningScanId] = useState<string | null>(null);
  // Bumped whenever the form is loaded with another bill, so an upload that
  // finishes late cannot attach itself to the wrong bill.
  const scanSeq = useRef(0);
  const setScan = (url: string, name = '') => {
    scanSeq.current += 1;
    setAttachmentUrl(attachmentId(url) ? url : '');
    setScanName(name);
    setScanUploading(false);
    setScanError('');
  };
  // When opened from GST → GSTR-2B → Create bill: the row being booked, so the
  // form is prefilled and the period is reconciled right after posting.
  const [from2b, setFrom2b] = useState<any | null>(null);
  // TDS under a section other than the automatic 194Q (rent 194I, fees
  // 194J, contractors 194C, commission 194H): the amount is deducted from
  // what the supplier is owed and credited to TDS Payable s.<section>.
  const [tdsSection, setTdsSection] = useState('');
  const [tdsRate, setTdsRate] = useState<number>(0);
  const [items, setItems] = useState<LineItem[]>([
    { id: 1, material_id: '', description: '', hsn_code: '71131910', unit: 'gm', gst_rate: 0, quantity: 1, gross_weight: 0, net_weight: 0, purity: 1.0, rate: 0, making_charges: 0 }
  ]);

  const fetchInvoices = async () => {
    setLoading(true);
    try {
      let url = `/purchases/invoices?from_date=${fromDate}&to_date=${toDate}&limit=1000`;
      if (selectedSupplierId) url += `&supplier_id=${selectedSupplierId}`;
      const res = await apiClient.get(url);
      let list = Array.isArray(res.data) ? res.data : [];

      if (searchQuery) {
        const q = searchQuery.toLowerCase();
        list = list.filter((inv: any) =>
          (inv.bill_no && inv.bill_no.toLowerCase().includes(q)) ||
          (inv.vendor_inv_no && inv.vendor_inv_no.toLowerCase().includes(q)) ||
          (inv.vendor_name && inv.vendor_name.toLowerCase().includes(q))
        );
      }

      setInvoices(list);
    } catch (err) {
      console.error('Failed to fetch purchases:', err);
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    fetchInvoices();
  }, [fromDate, toDate, selectedSupplierId, searchQuery]);

  useEffect(() => {
    const init = async () => {
      const searchParams = new URLSearchParams(window.location.search);
      const viewId = searchParams.get('view_id');
      if (viewId) {
        try {
          const res = await apiClient.get(`/purchases/invoices/${viewId}`);
          if (res.data) {
            setSelectedInvoice(res.data);
            setIsViewModalOpen(true);
          }
        } catch (e) {
          console.error('Failed to open voucher by view_id:', e);
        }
      }
    };
    init();
  }, []);

  const resetForm = () => {
    setEditingInvoiceId(null);
    setSupplierId('');
    setSelectedSupplierObj(null);
    setSupplierInvoiceNo('');
    setVendorInvoiceDate(today());
    setInvoiceDate(today());
    setIsRcm(false);
    setTdsSection('');
    setTdsRate(0);
    setPlaceOfSupply('08');
    setScan('');
    setItems([
      { id: 1, material_id: '', description: '', hsn_code: '71131910', unit: 'gm', gst_rate: 0, quantity: 1, gross_weight: 0, net_weight: 0, purity: 1.0, rate: 0, making_charges: 0 }
    ]);
  };

  // Sync selectedSupplierObj whenever supplierId changes
  useEffect(() => {
    if (!supplierId) {
      setSelectedSupplierObj(null);
      return;
    }
    let active = true;
    apiClient.get(`/parties/${supplierId}`)
      .then(res => {
        if (active && res.data) {
          const party = res.data;
          setSelectedSupplierObj(party);

          const suppG = (party.gstin || '').trim().toUpperCase();
          const isU = !suppG || suppG === 'UNREGISTERED' || suppG === 'N/A' || suppG === 'NONE';

          if (!isU) {
            setItems(prevItems => {
              prevItems.forEach(item => {
                if ((!item.gst_rate || item.gst_rate === 0) && item.material_id) {
                  apiClient.get(`/inventory/items/${item.material_id}`)
                    .then(mRes => {
                      if (mRes.data) {
                        const rVal = Number(mRes.data.gst_tax_rate ?? mRes.data.material_gst_rate ?? 0);
                        setItems(cur => cur.map(c => c.id === item.id ? { ...c, gst_rate: rVal } : c));
                      }
                    })
                    .catch(() => {});
                }
              });
              return prevItems;
            });
          }
        }
      })
      .catch(err => console.error('Failed to load party info by supplierId:', err));

    return () => { active = false; };
  }, [supplierId]);

  useEffect(() => {
    if (typeof window === 'undefined') return;
    const id = new URLSearchParams(window.location.search).get('from2b');
    if (!id) return;
    gstr2bApi.getEntry(Number(id)).then((res) => {
      const e = res.data;
      resetForm();
      setFrom2b(e);
      if (e.party_id) setSupplierId(e.party_id);
      setSupplierInvoiceNo(e.invoice_no || '');
      if (e.invoice_date) { setVendorInvoiceDate(e.invoice_date); setInvoiceDate(e.invoice_date); }
      setPlaceOfSupply(e.place_of_supply || String(e.supplier_gstin || '').slice(0, 2) || '08');
      setIsRcm(!!e.is_reverse_charge);
      setItems([{ id: 1, material_id: '', description: '', hsn_code: '', unit: 'pcs', gst_rate: Number(e.implied_gst_rate || 0), quantity: 1, gross_weight: 0, net_weight: 0, purity: 1.0, rate: Number(e.taxable || 0), making_charges: 0 }]);
      setIsDrawerOpen(true);
    }).catch((err) => alert(errorText(err, 'Could not load the GSTR-2B row')));
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  // /purchases?from_po=<id>: bill a purchase order. Its vendor and lines are
  // filled in; the order is marked converted once the bill is recorded.
  const [fromPo, setFromPo] = useState<{ id: string; doc_no: string } | null>(null);
  useEffect(() => {
    if (typeof window === 'undefined') return;
    const id = new URLSearchParams(window.location.search).get('from_po');
    if (!id) return;
    ordersApi.get(id).then((res) => {
      const po = res.data;
      resetForm();
      setFromPo({ id: po.id, doc_no: po.doc_no });
      setSupplierId(po.party_id);
      if (po.party_state_code) setPlaceOfSupply(String(po.party_state_code).padStart(2, '0'));
      setItems((po.lines || []).map((l, i) => {
        const qty = Number(l.quantity) || 1;
        const nw = Number(l.net_weight) || 0;
        return {
          id: i + 1, material_id: l.material_id || '', description: l.description || l.material_name || '',
          hsn_code: l.hsn_sac_code || '', unit: nw > 0 ? 'gm' : 'pcs', gst_rate: Number(l.material_gst_rate) || 0,
          quantity: qty, gross_weight: nw, net_weight: nw, purity: 1.0,
          rate: Number(l.material_value) / (nw > 0 ? nw : qty), making_charges: Number(l.making_charges) || 0,
        };
      }));
      setIsDrawerOpen(true);
      window.history.replaceState(null, '', '/purchases');
    }).catch(() => alert('Could not load the purchase order.'));
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  const openNewDrawer = () => {
    resetForm();
    setFromPo(null);
    setIsDrawerOpen(true);
  };
  useQuickCreate(openNewDrawer);   // header "+" → Purchase bill

  const openEditDrawer = async (id: string) => {
    try {
      let inv: any = null;
      try {
        const res = await apiClient.get(`/purchases/invoices/${id}`);
        inv = res.data;
      } catch (e) {
        inv = invoices.find(i => i.id === id);
      }
      if (!inv) return;

      setEditingInvoiceId(inv.id);
      setSupplierId(inv.vendor_id || '');
      setSelectedSupplierObj({
        id: inv.vendor_id,
        name: inv.vendor_name,
        gstin: inv.vendor_gstin || 'Unregistered',
        state_code: inv.place_of_supply || '08'
      });
      setSupplierInvoiceNo(inv.vendor_inv_no || '');
      setVendorInvoiceDate(inv.vendor_invoice_date || inv.bill_date);
      setInvoiceDate(inv.bill_date);
      setIsRcm(Boolean(inv.is_rcm_applicable));
      // 194Q is applied automatically from the supplier's flags; any other
      // section was an override on the bill and is carried into the form.
      if (inv.tds_section && inv.tds_section !== '194Q') { setTdsSection(inv.tds_section); setTdsRate(Number(inv.tds_rate) || 0); }
      else { setTdsSection(''); setTdsRate(0); }
      setPlaceOfSupply(inv.place_of_supply || '08');
      // A path saved before scans were stored has no file behind it: setScan drops it.
      setScan(inv.attachment_url || '');
      
      if (inv.items && inv.items.length > 0) {
        const loadedItems = await Promise.all(inv.items.map(async (i: any, idx: number) => {
          let rate = Number(i.gst_rate);
          if ((!rate || rate === 0) && i.material_id) {
            try {
              const mRes = await apiClient.get(`/inventory/items/${i.material_id}`);
              if (mRes.data) {
                rate = Number(mRes.data.gst_tax_rate ?? mRes.data.material_gst_rate ?? 0);
              }
            } catch (e) {}
          }
          return {
            id: idx + 1,
            material_id: i.material_id || '',
            description: i.material_name || i.description || '',
            hsn_code: i.hsn_sac_code || '71131910',
            unit: i.unit || 'gm',
            gst_rate: rate || 0,
            quantity: Number(i.quantity) || 1,
            gross_weight: Number(i.gross_weight) || 0,
            net_weight: Number(i.net_weight) || 0,
            purity: Number(i.purity) || 1.0,
            rate: Number(i.rate) || 0,
            making_charges: Number(i.making_charges) || 0
          };
        }));
        setItems(loadedItems);
      }
      setIsDrawerOpen(true);
    } catch (err) {
      console.error('Failed to load purchase voucher for edit:', err);
    }
  };

  // Repeat: the same supplier, items and rates as an earlier bill (a
  // monthly rent or a standing supplier), dated today, with a blank
  // supplier invoice number, posted as a NEW bill.
  const openRepeatDrawer = async (id: string) => {
    await openEditDrawer(id);
    const todayIso = today();
    setEditingInvoiceId(null);
    setSupplierInvoiceNo('');
    setVendorInvoiceDate(todayIso);
    setInvoiceDate(todayIso);
    setScan('');
  };

  // /purchases?repeat=<bill id>&recurring=<profile id>: this period's bill of a
  // recurring profile. The form opens as a Repeat; saving advances the profile.
  const [recurringProfileId, setRecurringProfileId] = useState<string | null>(null);
  useEffect(() => {
    if (typeof window === 'undefined') return;
    const q = new URLSearchParams(window.location.search);
    const repeat = q.get('repeat');
    if (!repeat) return;
    setRecurringProfileId(q.get('recurring'));
    openRepeatDrawer(repeat);
    window.history.replaceState(null, '', '/purchases');
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  const openDetailedView = async (id: string) => {
    try {
      const res = await apiClient.get(`/purchases/invoices/${id}`);
      if (res.data) {
        setSelectedInvoice(res.data);
        setIsViewModalOpen(true);
        return;
      }
    } catch (e) {
      console.warn('API get purchase detail fallback to local item array:', e);
    }
    const found = invoices.find(i => i.id === id);
    if (found) {
      setSelectedInvoice(found);
      setIsViewModalOpen(true);
    }
  };

  const addItem = () => {
    setItems([
      ...items,
      { id: Date.now(), material_id: '', description: '', hsn_code: '71131910', unit: 'gm', gst_rate: 0, quantity: 1, gross_weight: 0, net_weight: 0, purity: 1.0, rate: 0, making_charges: 0 }
    ]);
  };

  const removeItem = (id: number) => {
    if (items.length > 1) {
      setItems(items.filter(i => i.id !== id));
    }
  };

  const handleItemSelect = (id: number, stockItem?: StockItem) => {
    setItems(items.map(item => {
      if (item.id === id) {
        if (!stockItem) return item;
        const rateVal = Number(stockItem.material_gst_rate ?? stockItem.gst_tax_rate ?? 0);
        return {
          ...item,
          material_id: stockItem.id,
          description: stockItem.name,
          hsn_code: stockItem.hsn_code,
          unit: stockItem.unit || 'gm',
          gst_rate: rateVal,
          // A service (rent, fees) has no weight: the rate is the bill's taxable amount.
          is_service: String(stockItem.category || '').toLowerCase() === 'service',
          gross_weight: String(stockItem.category || '').toLowerCase() === 'service' ? 0 : item.gross_weight,
          net_weight: String(stockItem.category || '').toLowerCase() === 'service' ? 0 : item.net_weight,
          quantity: String(stockItem.category || '').toLowerCase() === 'service' ? 1 : item.quantity
        };
      }
      return item;
    }));
  };

  const updateItemField = (id: number, field: keyof LineItem, value: any) => {
    setItems(items.map(item => item.id === id ? { ...item, [field]: value } : item));
  };

  // The type to declare for a picked file. Some systems leave file.type empty,
  // so the extension is the fallback; the server decides from the file's bytes.
  const scanContentType = (file: File): string => {
    const declared = (file.type || '').toLowerCase();
    if (declared === 'image/jpg') return 'image/jpeg';
    if (declared) return declared;
    const ext = file.name.split('.').pop()?.toLowerCase() || '';
    return ({ pdf: 'application/pdf', jpg: 'image/jpeg', jpeg: 'image/jpeg', png: 'image/png', webp: 'image/webp' } as Record<string, string>)[ext] || '';
  };

  // Upload the scan as soon as it is picked; the bill keeps the returned URL.
  // If the upload fails, a scan already on the bill stays as it was.
  const handleBillScanUpload = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const input = e.target;
    const file = input.files?.[0];
    input.value = '';               // so the same file can be picked again after an error
    if (!file) return;

    const contentType = scanContentType(file);
    if (!ATTACHMENT_TYPES.includes(contentType)) {
      setScanError('Only PDF, JPEG, PNG or WebP files can be attached.');
      return;
    }
    if (file.size > ATTACHMENT_MAX_BYTES) {
      setScanError(`This file is ${(file.size / (1024 * 1024)).toFixed(1)} MB; the limit is 5 MB.`);
      return;
    }
    if (file.size === 0) {
      setScanError('The file is empty.');
      return;
    }

    const seq = ++scanSeq.current;
    setScanError('');
    setScanUploading(true);
    try {
      const res = await attachmentsApi.upload(file, file.name, contentType);
      if (seq !== scanSeq.current) return;      // the form moved on to another bill
      if (!attachmentId(res.data?.url)) throw new Error('The server did not return a stored file.');
      setAttachmentUrl(res.data.url);
      setScanName(res.data.file_name || file.name);
    } catch (err: any) {
      if (seq !== scanSeq.current) return;
      console.error('Bill scan upload failed:', err);
      setScanError(errorText(err, 'The scan could not be uploaded. Check the connection and try again.'));
    } finally {
      if (seq === scanSeq.current) setScanUploading(false);
    }
  };

  // Open a stored scan in a new tab. The file needs the Authorization header,
  // so it is fetched through the API client and shown from a blob URL; a plain
  // link to /api/v1/attachments/<id> would arrive without the token.
  const viewScan = async (url: string) => {
    const id = attachmentId(url);
    if (!id || openingScanId) return;
    // The tab is opened inside the click. Opened after the download finishes,
    // it would count as a pop-up and be blocked.
    const tab = window.open('', '_blank');
    if (tab) {
      tab.opener = null;
      tab.document.title = 'Bill scan';
      tab.document.body.textContent = 'Loading the scan…';
    }
    setOpeningScanId(id);
    try {
      const res = await attachmentsApi.download(id);
      const type = String(res.headers['content-type'] || '').split(';')[0].trim().toLowerCase();
      // Only the four stored types are ever shown from this page's origin.
      if (!ATTACHMENT_TYPES.includes(type)) throw new Error(`Unexpected file type: ${type || 'unknown'}`);
      const blobUrl = URL.createObjectURL(new Blob([res.data], { type }));
      if (tab && !tab.closed) {
        tab.location.replace(blobUrl);
      } else {
        // No tab (pop-ups blocked): save the file instead.
        const a = document.createElement('a');
        a.href = blobUrl;
        a.download = `bill-scan.${type === 'application/pdf' ? 'pdf' : type.split('/')[1].replace('jpeg', 'jpg')}`;
        document.body.appendChild(a);
        a.click();
        a.remove();
      }
      setTimeout(() => URL.revokeObjectURL(blobUrl), 5 * 60 * 1000);
    } catch (err: any) {
      if (tab && !tab.closed) tab.close();
      console.error('Could not open the bill scan:', err);
      alert(err?.response?.status === 404
        ? 'This scan is no longer on file.'
        : 'The scan could not be opened. Check the connection and try again.');
    } finally {
      setOpeningScanId(null);
    }
  };

  // Multi-Rate GST Grouping Engine
  const isIntraState = placeOfSupply === '08';
  
  const suppGstin = (selectedSupplierObj?.gstin || '').trim().toUpperCase();
  const isUnregisteredSupplier = Boolean(
    selectedSupplierObj && (!suppGstin || suppGstin === 'UNREGISTERED' || suppGstin === 'N/A' || suppGstin === 'NONE')
  );

  // Calculations
  let totalTaxableSubtotal = 0;
  let totalTaxAmount = 0;
  const rateBuckets: Record<number, { taxable: number; taxAmount: number }> = {};

  items.forEach(item => {
    const qty = Number(item.quantity) || 1;
    const netWt = Number(item.net_weight) || 0;
    const rate = Number(item.rate) || 0;
    const making = Number(item.making_charges) || 0;

    const matVal = netWt > 0 ? (netWt * rate) : (qty * rate);
    const taxable = matVal + making;
    
    // Effective GST rate: 0% for URD, otherwise exact rate from Item Master
    const effectiveGstRate = (isUnregisteredSupplier && !isRcm)
      ? 0
      : Number(item.gst_rate ?? 0);

    const tax = taxable * (effectiveGstRate / 100.0);

    totalTaxableSubtotal += taxable;
    totalTaxAmount += tax;

    if (!rateBuckets[effectiveGstRate]) {
      rateBuckets[effectiveGstRate] = { taxable: 0, taxAmount: 0 };
    }
    rateBuckets[effectiveGstRate].taxable += taxable;
    rateBuckets[effectiveGstRate].taxAmount += tax;
  });

  const grandTotal = totalTaxableSubtotal + totalTaxAmount;

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!supplierId) {
      alert('Please select a supplier from master records');
      return;
    }
    if (!isUnregisteredSupplier && !supplierInvoiceNo) {
      alert('Please enter supplier invoice number');
      return;
    }
    const validItems = items.filter(i => i.rate > 0);
    if (validItems.length === 0) {
      alert('Please enter rate and quantity for at least one purchase item');
      return;
    }
    if (scanUploading) {
      alert('The bill scan is still uploading. Save once it has finished.');
      return;
    }

    setSubmitting(true);
    try {
      const payload = {
        supplier_id: supplierId,
        invoice_date: invoiceDate,
        supplier_invoice_no: supplierInvoiceNo || `URD-${invoiceDate.replace(/-/g, '')}`,
        vendor_invoice_date: vendorInvoiceDate || invoiceDate,
        place_of_supply: placeOfSupply,
        attachment_url: attachmentId(attachmentUrl) ? attachmentUrl : null,
        is_rcm: isRcm,
        tds_override: tdsSection && tdsRate > 0 ? { section: tdsSection, rate_pct: Number(tdsRate) } : undefined,
        items: validItems.map(i => ({
          material_id: i.material_id,
          description: i.description,
          hsn_code: i.hsn_code,
          gst_rate: Number(i.gst_rate) || 0,
          quantity: Number(i.quantity) || 1.0,
          gross_weight: Number(i.gross_weight) || 0.0,
          net_weight: Number(i.net_weight) || 0.0,
          purity: Number(i.purity) || 1.0,
          rate: Number(i.rate) || 0.0,
          making_charges: Number(i.making_charges) || 0.0
        })),
        reason: editingInvoiceId ? 'Purchase voucher update' : 'Purchase voucher entry'
      };

      if (editingInvoiceId) {
        const res = await apiClient.put(`/purchases/invoices/${editingInvoiceId}`, payload);
        alert(res.data?.message || `Bill reversed and re-posted as ${res.data?.bill_no || 'a new number'}.`);
      } else {
        const posted = await apiClient.post('/purchases/invoices', payload);
        if (fromPo) {
          try { await ordersApi.markConverted(fromPo.id, posted.data?.bill_no || 'Billed'); } catch { /* the order stays open */ }
          setFromPo(null);
        }
        if (recurringProfileId) {
          try { await recurringApi.advance(recurringProfileId, posted.data?.bill_no); } catch { /* shown as still due under Recurring */ }
          setRecurringProfileId(null);
        }
        if (from2b) {
          try {
            const rec = await gstr2bApi.reconcile(String(from2b.return_period || '').replace(/^(\d{4})(\d{2})$/, '$1-$2'));
            alert(`Purchase invoice recorded and GSTR-2B ${from2b.return_period} reconciled: ${rec.data?.matched ?? '?'} matched.`);
          } catch {
            alert('Purchase invoice recorded. Run Reconcile on the GSTR-2B tab to pair it with the portal row.');
          }
          setFrom2b(null);
          window.history.replaceState(null, '', '/purchases');
        } else {
          alert('Purchase invoice recorded successfully!');
        }
      }

      setIsDrawerOpen(false);
      resetForm();
      fetchInvoices();
    } catch (err: any) {
      console.error('Purchase post error:', err);
      alert(errorText(err, 'Failed to record purchase invoice'));
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div className="space-y-6">
      <div className="flex items-center justify-between">
        <div>
          <h1 className="text-3xl font-playfair font-bold text-textPrimary">Purchase Register & Inward ITC</h1>
          <p className="text-textSecondary mt-1">[CGST Rule 56(4)] Edit purchase bills, vendor dates, vendor bill scans & ITC tax register.</p>
        </div>
        <button 
          onClick={openNewDrawer}
          className="flex items-center gap-2 px-4 py-2 bg-gold-gradient text-background font-semibold rounded-lg hover:opacity-90 transition-opacity"
        >
          <Plus className="w-4 h-4" /> Record Purchase Invoice
        </button>
      </div>

      {/* Filters Toolbar */}
      <div className="glass-card p-4 flex flex-wrap items-center gap-4 border border-border">
        <div className="flex-1 min-w-[240px] relative">
          <Search className="w-4 h-4 absolute left-3 top-1/2 -translate-y-1/2 text-textSecondary" />
          <input
            type="text"
            placeholder="Search by Bill No, Vendor Inv No, Supplier Name..."
            value={searchQuery}
            onChange={(e) => setSearchQuery(e.target.value)}
            className="w-full bg-surface border border-border rounded-lg pl-9 pr-4 py-2 text-sm text-textPrimary placeholder-textSecondary focus:outline-none focus:border-primary"
          />
        </div>

        <div className="flex items-center gap-2">
          <Calendar className="w-4 h-4 text-primary" />
          <input
            type="date"
            value={fromDate}
            onChange={(e) => setFromDate(e.target.value)}
            className="bg-surface border border-border rounded-lg px-3 py-2 text-sm text-textPrimary focus:outline-none focus:border-primary"
          />
          <span className="text-textSecondary text-xs">to</span>
          <input
            type="date"
            value={toDate}
            onChange={(e) => setToDate(e.target.value)}
            className="bg-surface border border-border rounded-lg px-3 py-2 text-sm text-textPrimary focus:outline-none focus:border-primary"
          />
        </div>

        <div className="w-[220px]">
          <PartySelect
            partyType="Supplier"
            value={selectedSupplierId}
            onChange={(partyId) => setSelectedSupplierId(partyId)}
            placeholder="Filter Supplier"
          />
        </div>

        {(searchQuery || selectedSupplierId || fromDate !== financialYearStart()) && (
          <button
            onClick={() => {
              setSearchQuery('');
              setSelectedSupplierId('');
              setFromDate(financialYearStart());
              setToDate(today());
            }}
            className="px-3 py-2 bg-surface border border-border text-textSecondary hover:text-textPrimary rounded-lg text-xs font-semibold"
          >
            Reset Filters
          </button>
        )}
      </div>

      <div className="glass-card">
        <div className="p-4">
          <div className="overflow-x-auto">
            {loading ? (
              <div className="animate-pulse space-y-4 py-4">
                <div className="h-8 bg-black/5 rounded w-full"></div>
                <div className="h-8 bg-black/5 rounded w-full"></div>
              </div>
            ) : invoices.length === 0 ? (
              <div className="text-center py-12 text-textSecondary">
                No purchase invoices recorded yet. Click 'Record Purchase Invoice' to enter your first inward bill.
              </div>
            ) : (
              <table className="w-full text-left text-sm">
                <thead className="text-textSecondary border-b border-border">
                  <tr>
                    <th className="pb-3 font-medium">Bill No</th>
                    <th className="pb-3 font-medium">Vendor Inv Date</th>
                    <th className="pb-3 font-medium">Vendor Inv No</th>
                    <th className="pb-3 font-medium">Supplier / Vendor</th>
                    <th className="pb-3 font-medium">Place of Supply</th>
                    <th className="pb-3 font-medium text-right">Taxable Value</th>
                    <th className="pb-3 font-medium text-right">ITC Tax</th>
                    <th className="pb-3 font-medium text-right">TDS 194Q</th>
                    <th className="pb-3 font-medium text-right">Total Amount</th>
                    <th className="pb-3 font-medium">Scan</th>
                    <th className="pb-3 font-medium">Actions</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-border">
                  {invoices.map((inv) => {
                    const itcTax = Number(inv.total_gst) || (Number(inv.cgst_amount || 0) + Number(inv.sgst_amount || 0) + Number(inv.igst_amount || 0));
                    const isHistory = inv.status === 'Amended' || inv.status === 'Cancelled';
                    return (
                      <tr key={inv.id} className={`hover:bg-black/5 transition-colors ${isHistory ? 'opacity-60' : ''}`}>
                        <td className="py-4 font-mono font-medium text-textPrimary">
                          {inv.bill_no}
                          {/* Amendment chain: an amended bill stays on file and points
                              at the bill that replaced it; the replacement points back. */}
                          {inv.status === 'Amended' && (
                            <span className="block text-[10px] font-sans text-warning">
                              Amended → {inv.amended_by_bill_no ? (
                                <button className="underline" onClick={() => openDetailedView(inv.amended_by_invoice_id)}>{inv.amended_by_bill_no}</button>
                              ) : '—'}
                            </span>
                          )}
                          {inv.amends_bill_no && (
                            <span className="block text-[10px] font-sans text-textSecondary">
                              amends <button className="underline" onClick={() => openDetailedView(inv.amends_invoice_id)}>{inv.amends_bill_no}</button>
                            </span>
                          )}
                          {inv.status === 'Cancelled' && <span className="block text-[10px] font-sans text-danger">Cancelled</span>}
                        </td>
                        <td className="py-4 text-textSecondary">{inv.vendor_invoice_date || inv.bill_date}</td>
                        <td className="py-4 font-mono text-textSecondary">{inv.vendor_inv_no}</td>
                        <td className="py-4 font-medium text-textPrimary">{inv.vendor_name}</td>
                        <td className="py-4 text-textSecondary text-xs">{inv.place_of_supply || '08 - Rajasthan'}</td>
                        <td className="py-4 text-right text-textSecondary">{formatCurrency(inv.subtotal_value || 0)}</td>
                        <td className="py-4 text-right text-emerald-700 font-mono font-semibold">{formatCurrency(itcTax)}</td>
                        <td className="py-4 text-right font-mono text-xs" title={Number(inv.tds_amount) > 0 ? `${inv.tds_section} @ ${inv.tds_rate}% on ${formatCurrency(inv.tds_base || 0)}` : 'No TDS on this bill'}>
                          {Number(inv.tds_amount) > 0
                            ? <span className="text-warning font-semibold">− {formatCurrency(inv.tds_amount)}</span>
                            : <span className="text-textSecondary">—</span>}
                        </td>
                        <td className="py-4 text-right font-medium text-primary">{formatCurrency(inv.grand_total || 0)}</td>
                        <td className="py-4">
                          {/* Only a stored file is offered; a path saved before scans
                              were kept has nothing behind it and reads as "No scan". */}
                          {attachmentId(inv.attachment_url) ? (
                            <button
                              type="button"
                              onClick={() => viewScan(inv.attachment_url)}
                              disabled={openingScanId !== null}
                              title="Open the supplier's bill scan in a new tab"
                              className="px-2 py-1 bg-black/5 text-textPrimary border border-border rounded hover:bg-black/10 text-xs font-medium flex items-center gap-1 whitespace-nowrap disabled:opacity-50"
                            >
                              <FileImage className="w-3.5 h-3.5 text-primary" />
                              {openingScanId === attachmentId(inv.attachment_url) ? 'Opening…' : 'View scan'}
                            </button>
                          ) : (
                            <span className="text-textSecondary text-xs">No scan</span>
                          )}
                        </td>
                        <td className="py-4 flex items-center gap-2">
                          {!isHistory && (
                            <button
                              onClick={() => openEditDrawer(inv.id)}
                              title="Amend: the bill is reversed and re-posted under a new number; nothing posted is deleted"
                              className="px-2 py-1 bg-black/5 text-textPrimary border border-border rounded hover:bg-black/10 text-xs font-medium flex items-center gap-1"
                            >
                              <Edit3 className="w-3.5 h-3.5 text-primary" /> Amend
                            </button>
                          )}
                          {!isHistory && (
                            <button
                              onClick={() => openRepeatDrawer(inv.id)}
                              title="Repeat: a new bill with the same supplier and lines, dated today (monthly rent, standing supplier)"
                              className="px-2 py-1 bg-black/5 text-textPrimary border border-border rounded hover:bg-black/10 text-xs font-medium flex items-center gap-1"
                            >
                              <Copy className="w-3.5 h-3.5 text-primary" /> Repeat
                            </button>
                          )}
                          <button 
                            onClick={() => openDetailedView(inv.id)}
                            className="px-2 py-1 bg-primary/20 text-primary border border-primary/30 rounded hover:bg-primary/30 text-xs font-medium flex items-center gap-1"
                          >
                            <Eye className="w-3.5 h-3.5" /> View
                          </button>
                        </td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>
            )}
          </div>
        </div>
      </div>

      {/* Record / Edit Purchase Drawer */}
      {isDrawerOpen && (
        <div className="fixed inset-0 z-50 flex justify-end bg-black/50 backdrop-blur-sm">
          <div className="w-[660px] h-full bg-surface border-l border-border p-6 overflow-y-auto space-y-6">
            <div className="flex items-center justify-between border-b border-border pb-4">
              <div>
                <h2 className="text-2xl font-playfair font-bold text-textPrimary">
                  {editingInvoiceId ? 'Amend Purchase Voucher' : 'Record Purchase Voucher'}
                </h2>
                <p className="text-xs text-textSecondary mt-0.5">
                  {editingInvoiceId
                    ? 'The original bill is reversed and kept on file; the corrected bill is posted under a new number (/A1, /A2, ...).'
                    : 'Inward commodity bill, vendor bill date & Input Tax Credit (ITC)'}
                </p>
              </div>
              <button onClick={() => setIsDrawerOpen(false)} className="text-textSecondary hover:text-textPrimary">
                <X className="w-6 h-6" />
              </button>
            </div>

            <form onSubmit={handleSubmit} className="space-y-6">
              {from2b && (
                <div className="rounded-lg border border-primary/40 bg-primary/10 p-3 text-xs text-textPrimary">
                  From GSTR-2B {from2b.return_period}: {from2b.supplier_name || from2b.supplier_gstin}, invoice {from2b.invoice_no} dated {from2b.invoice_date}, taxable {formatCurrency(Number(from2b.taxable || 0))} at {from2b.implied_gst_rate}% GST.
                  {!from2b.party_id && <span className="block mt-1 text-warning">No party has this GSTIN yet: use “Create new party” in the supplier box below (details prefilled).</span>}
                  <span className="block mt-1 text-textSecondary">Pick the item(s) for the line; weights and rate as on the supplier's invoice. After posting, the period is reconciled automatically.</span>
                </div>
              )}
              <div className="space-y-2">
                <label className="text-xs text-textSecondary font-medium">Select Supplier (Sundry Creditors) *</label>
                <PartySelect 
                  partyType="Supplier" 
                  createDefaults={from2b ? { gstin: from2b.supplier_gstin, tradeName: from2b.supplier_name || '', stateCode: String(from2b.supplier_gstin || '').slice(0, 2) } : undefined}
                  value={supplierId}
                  onChange={(id, partyObj) => {
                    setSupplierId(id);
                    setSelectedSupplierObj(partyObj || null);
                    if (partyObj?.state_code) {
                      setPlaceOfSupply(partyObj.state_code);
                    }
                  }} 
                  placeholder="Search supplier name..." 
                />
                {selectedSupplierObj && ((selectedSupplierObj.gstin || '').trim().toUpperCase() === 'UNREGISTERED' || !selectedSupplierObj.gstin) && (
                  <div className="mt-2 p-2.5 bg-amber-500/10 border border-amber-500/30 rounded-lg flex items-center justify-between text-xs text-amber-700 font-medium">
                    <div className="flex items-center gap-1.5">
                      <AlertCircle className="w-4 h-4 shrink-0 text-amber-700" />
                      <span>Unregistered Supplier (URD): Forward GST Tax = ₹0.00 & ITC Ineligible [CGST Sec 9(4)]</span>
                    </div>
                    <Badge variant="warning">URD Purchase</Badge>
                  </div>
                )}
              </div>

              <div className="grid grid-cols-3 gap-4">
                <div className="space-y-2">
                  <label className="text-xs text-textSecondary font-medium">
                    Vendor Invoice No {isUnregisteredSupplier ? '(Optional for URD)' : '*'}
                  </label>
                  <input 
                    type="text" 
                    value={supplierInvoiceNo}
                    onChange={(e) => setSupplierInvoiceNo(e.target.value)}
                    required={!isUnregisteredSupplier}
                    className="w-full bg-surface border border-border rounded-lg px-3 py-2 text-sm text-textPrimary focus:border-primary outline-none font-mono"
                    placeholder={isUnregisteredSupplier ? 'Optional for URD' : 'INV/2026/001'}
                  />
                </div>
                <div className="space-y-2">
                  <label className="text-xs text-textSecondary font-medium">
                    Vendor Invoice Date {isUnregisteredSupplier ? '(Optional for URD)' : '*'}
                  </label>
                  <input 
                    type="date" 
                    value={vendorInvoiceDate}
                    onChange={(e) => setVendorInvoiceDate(e.target.value)}
                    className="w-full bg-surface border border-border rounded-lg px-3 py-2 text-sm text-textPrimary focus:border-primary outline-none"
                  />
                </div>
                <div className="space-y-2">
                  <label className="text-xs text-textSecondary font-medium">Posting Date *</label>
                  <input 
                    type="date" 
                    value={invoiceDate}
                    onChange={(e) => setInvoiceDate(e.target.value)}
                    className="w-full bg-surface border border-border rounded-lg px-3 py-2 text-sm text-textPrimary focus:border-primary outline-none"
                  />
                </div>
              </div>

              <div className="space-y-2">
                <label className="text-xs text-textSecondary font-medium flex items-center gap-1">
                  <MapPin className="w-3.5 h-3.5 text-primary" /> Place of Supply (Supplier State) *
                </label>
                <select
                  value={placeOfSupply}
                  onChange={(e) => setPlaceOfSupply(e.target.value)}
                  className="w-full bg-surface border border-border rounded-lg px-3 py-2 text-sm text-textPrimary focus:border-primary outline-none font-medium"
                >
                  {INDIAN_STATES.map(s => (
                    <option key={s.code} value={s.code}>{s.name}</option>
                  ))}
                </select>
              </div>

              {/* Vendor Invoice Scan Upload */}
              <div className="p-3 bg-background border border-border rounded-xl space-y-2">
                <div className="flex items-center justify-between">
                  <label className="text-xs font-semibold text-textPrimary flex items-center gap-1.5">
                    <FileImage className="w-4 h-4 text-primary" /> Attach Original Vendor Bill Image / Scan (Optional)
                  </label>
                  {scanUploading ? (
                    <span className="text-textSecondary flex items-center gap-1 text-[11px] font-medium" role="status">
                      <Upload className="w-3 h-3 animate-pulse" /> Uploading…
                    </span>
                  ) : attachmentUrl ? (
                    <span className="text-emerald-700 flex items-center gap-1 text-[11px] font-medium">
                      <CheckCircle2 className="w-3 h-3" /> Stored
                    </span>
                  ) : null}
                </div>
                <input 
                  type="file"
                  accept="application/pdf,image/jpeg,image/png,image/webp,.pdf,.jpg,.jpeg,.png,.webp"
                  onChange={handleBillScanUpload}
                  disabled={scanUploading}
                  className="text-xs text-textSecondary file:mr-2 file:py-1 file:px-2.5 file:rounded file:border-0 file:text-xs file:bg-black/5 file:text-textPrimary hover:file:bg-black/10 disabled:opacity-50"
                />
                <p className="text-[11px] text-textSecondary">PDF, JPEG, PNG or WebP, up to 5 MB. The file is uploaded as soon as it is chosen.</p>
                {scanError && (
                  <p className="text-[11px] text-danger flex items-center gap-1" role="alert">
                    <AlertCircle className="w-3.5 h-3.5 shrink-0" /> {scanError}
                  </p>
                )}
                {attachmentUrl && !scanUploading && (
                  <div className="flex items-center justify-between gap-2 rounded border border-border bg-surface px-2.5 py-1.5">
                    <span className="text-xs text-textPrimary truncate">{scanName || 'Scan on file for this bill'}</span>
                    <span className="flex items-center gap-2 shrink-0">
                      <button
                        type="button"
                        onClick={() => viewScan(attachmentUrl)}
                        disabled={openingScanId !== null}
                        className="px-2 py-1 bg-black/5 text-textPrimary border border-border rounded hover:bg-black/10 text-xs font-medium flex items-center gap-1 disabled:opacity-50"
                      >
                        <Eye className="w-3.5 h-3.5 text-primary" /> {openingScanId ? 'Opening…' : 'View scan'}
                      </button>
                      <button
                        type="button"
                        onClick={() => setScan('')}
                        title="Take the scan off this bill"
                        className="px-2 py-1 bg-black/5 text-textPrimary border border-border rounded hover:bg-black/10 text-xs font-medium flex items-center gap-1"
                      >
                        <X className="w-3.5 h-3.5" /> Remove
                      </button>
                    </span>
                  </div>
                )}
              </div>

              <div className="p-3 bg-black/5 border border-border rounded-lg flex items-center justify-between">
                <label className="flex items-center gap-2 cursor-pointer">
                  <input 
                    type="checkbox" 
                    checked={isRcm}
                    onChange={(e) => setIsRcm(e.target.checked)}
                    className="rounded border-border bg-surface text-primary focus:ring-primary/20 w-4 h-4"
                  />
                  <span className="text-xs text-textPrimary font-medium">Old Gold / RCM Purchase (Reverse Charge Mechanism - Notif 13/2017)</span>
                </label>
              </div>

              {/* TDS on services: rent, professional fees, contractors, commission */}
              <div className="p-3 bg-black/5 border border-border rounded-lg space-y-2">
                <div className="flex flex-wrap items-center gap-3">
                  <label className="text-xs text-textPrimary font-medium">TDS to deduct</label>
                  <select
                    value={tdsSection}
                    onChange={(e) => {
                      const sec = e.target.value;
                      setTdsSection(sec);
                      const def: Record<string, number> = { '194I': 10, '194J': 10, '194C': 1, '194H': 2 };
                      setTdsRate(sec in def ? def[sec] : 0);
                    }}
                    className="px-2 py-1.5 bg-surface border border-border rounded text-xs text-textPrimary"
                  >
                    <option value="">None / automatic (s.194Q on goods, per supplier flags)</option>
                    <option value="194I">194I — Rent (land, building, furniture)</option>
                    <option value="194J">194J — Professional / technical fees</option>
                    <option value="194C">194C — Contractor / job work</option>
                    <option value="194H">194H — Commission / brokerage</option>
                  </select>
                  {tdsSection && (
                    <label className="flex items-center gap-1 text-xs text-textSecondary">
                      Rate %
                      <input type="number" min={0} max={30} step={0.01} value={tdsRate}
                        onChange={(e) => setTdsRate(Number(e.target.value))}
                        className="w-20 px-2 py-1 bg-surface border border-border rounded text-xs text-textPrimary text-right" />
                    </label>
                  )}
                  {tdsSection && tdsRate > 0 && (
                    <span className="text-xs text-textSecondary">
                      Deduct <span className="font-mono text-textPrimary">{formatCurrency(totalTaxableSubtotal * tdsRate / 100)}</span> on the taxable value; pay the supplier <span className="font-mono text-textPrimary">{formatCurrency(grandTotal - totalTaxableSubtotal * tdsRate / 100)}</span>
                    </span>
                  )}
                </div>
                <p className="text-[11px] text-textSecondary">Thresholds (₹2.4 lakh a year for rent, ₹30,000 for fees) are your call: leave this at None below them. The deduction is credited to TDS Payable s.&lt;section&gt;, created on first use, and the supplier is credited net.</p>
              </div>

              {/* Items Section */}
              <div className="space-y-4">
                <div className="flex justify-between items-center">
                  <h4 className="text-sm font-playfair font-semibold text-textPrimary">Purchased Line Items</h4>
                  <button type="button" onClick={addItem} className="text-xs text-primary flex items-center gap-1 hover:text-textPrimary font-medium">
                    <Plus className="w-4 h-4" /> Add Line
                  </button>
                </div>

                <div className="space-y-3">
                  {items.map((item, idx) => {
                    const qty = Number(item.quantity) || 1;
                    const netWt = Number(item.net_weight) || 0;
                    const rate = Number(item.rate) || 0;
                    const making = Number(item.making_charges) || 0;
                    const lineMatValue = netWt > 0 ? (netWt * rate) : (qty * rate);

                    return (
                      <div key={item.id} className="p-4 bg-surface/50 border border-border rounded-xl space-y-3">
                        <div className="flex justify-between items-center">
                          <span className="text-xs text-primary font-semibold">Item #{idx + 1}</span>
                          {items.length > 1 && (
                            <button type="button" onClick={() => removeItem(item.id)} className="text-textSecondary hover:text-danger">
                              <Trash2 className="w-4 h-4" />
                            </button>
                          )}
                        </div>

                        <div className="space-y-2">
                          <label className="text-xs text-textSecondary">Select Stock Item Master *</label>
                          <ItemSelect
                            value={item.material_id}
                            onChange={(id, stockItem) => handleItemSelect(item.id, stockItem)}
                            placeholder="Search gold, gems, silver master..."
                          />
                        </div>

                        <div className="grid grid-cols-4 gap-3">
                          <div>
                            <label className="text-[11px] text-textSecondary">Qty ({item.unit || 'Pcs'})</label>
                            <input 
                              type="number" 
                              value={item.quantity || ''}
                              onChange={(e) => updateItemField(item.id, 'quantity', Number(e.target.value))}
                              className="w-full bg-background border border-border rounded px-2 py-1 text-xs text-textPrimary focus:border-primary outline-none"
                              placeholder="1.0"
                            />
                          </div>
                          {!item.is_service && (
                          <div>
                            <label className="text-[11px] text-textSecondary">Gross Wt ({item.unit || 'gm'})</label>
                            <input 
                              type="number" 
                              value={item.gross_weight || ''}
                              onChange={(e) => updateItemField(item.id, 'gross_weight', Number(e.target.value))}
                              className="w-full bg-background border border-border rounded px-2 py-1 text-xs text-textPrimary focus:border-primary outline-none"
                              placeholder="Optional"
                            />
                          </div>
                          )}
                          {!item.is_service && (
                          <div>
                            <label className="text-[11px] text-textSecondary">Net Wt ({item.unit || 'gm'})</label>
                            <input 
                              type="number" 
                              value={item.net_weight || ''}
                              onChange={(e) => updateItemField(item.id, 'net_weight', Number(e.target.value))}
                              className="w-full bg-background border border-border rounded px-2 py-1 text-xs text-textPrimary focus:border-primary outline-none"
                              placeholder="Optional"
                            />
                          </div>
                          )}
                          <div>
                            <label className="text-[11px] text-textSecondary">{item.is_service ? 'Taxable amount (₹) *' : `Rate / ${netWt > 0 ? (item.unit || 'gm') : (item.unit || 'Pcs')} (₹) *`}</label>
                            <input 
                              type="number" 
                              value={item.rate || ''}
                              onChange={(e) => updateItemField(item.id, 'rate', Number(e.target.value))}
                              className="w-full bg-background border border-border rounded px-2 py-1 text-xs text-textPrimary focus:border-primary outline-none font-mono"
                              placeholder="0.00"
                            />
                          </div>
                        </div>

                        <div className="grid grid-cols-3 gap-3">
                          <div>
                            <label className="text-[11px] text-primary font-medium">GST Rate (Item Master 🔒)</label>
                            <input 
                              type="text" 
                              readOnly
                              disabled
                              value={isUnregisteredSupplier && !isRcm ? '0% (URD)' : `${Number(item.gst_rate ?? 0)}%`}
                              className="w-full bg-black/5 border border-primary/30 rounded px-2 py-1 text-xs text-primary font-mono font-bold cursor-not-allowed"
                            />
                          </div>
                          <div>
                            <label className="text-[11px] text-textSecondary">Making Charges (₹ Optional)</label>
                            <input 
                              type="number" 
                              value={item.making_charges || ''}
                              onChange={(e) => updateItemField(item.id, 'making_charges', Number(e.target.value))}
                              className="w-full bg-background border border-border rounded px-2 py-1 text-xs text-textPrimary focus:border-primary outline-none"
                              placeholder="0.00"
                            />
                          </div>
                          <div>
                            <label className="text-[11px] text-textSecondary">HSN Code (Item Master 🔒)</label>
                            <input 
                              type="text" 
                              readOnly
                              disabled
                              value={item.hsn_code}
                              className="w-full bg-black/5 border border-border rounded px-2 py-1 text-xs text-textSecondary font-mono cursor-not-allowed"
                            />
                          </div>
                        </div>

                        {/* Live Calculation Formula Hint */}
                        <div className="text-[11px] text-textSecondary bg-black/5 p-2 rounded flex justify-between items-center font-mono">
                          <span>
                            Formula: {netWt > 0 ? `${netWt} ${item.unit || 'gm'} Net Wt × ${formatCurrency(rate)}` : `${qty} ${item.unit || 'Pcs'} Qty × ${formatCurrency(rate)}`}
                          </span>
                          <span className="text-primary font-semibold">Line Value: {formatCurrency(lineMatValue + making)}</span>
                        </div>
                      </div>
                    );
                  })}
                </div>
              </div>

              {/* Dynamic Multi-Rate State GST Breakdown Box */}
              <div className="p-4 bg-background border border-primary/30 rounded-xl space-y-3">
                <div className="flex items-center justify-between border-b border-border pb-2">
                  <div className="flex items-center gap-2">
                    <Calculator className="w-4 h-4 text-primary" />
                    <span className="text-sm font-semibold text-textPrimary">Multi-Rate Itemized GST Breakdown</span>
                  </div>
                  <Badge variant={isIntraState ? 'success' : 'warning'}>
                    {isIntraState ? 'Intra-State (CGST + SGST)' : 'Inter-State (IGST)'}
                  </Badge>
                </div>

                <div className="space-y-2 text-xs text-textSecondary">
                  <div className="flex justify-between text-textPrimary font-medium">
                    <span>Taxable Material Subtotal:</span>
                    <span className="font-mono">{formatCurrency(totalTaxableSubtotal)}</span>
                  </div>

                  {isUnregisteredSupplier && !isRcm ? (
                    <div className="p-3 bg-surface/80 border border-amber-500/30 rounded-lg space-y-1">
                      <div className="flex justify-between text-textPrimary font-medium text-xs">
                        <span>Forward Charge GST Tax (URD):</span>
                        <span className="font-mono text-emerald-700 font-bold">₹0.00</span>
                      </div>
                      <p className="text-[11px] text-textSecondary">
                        Supplier is Unregistered — No GST is charged on bill and 0 ITC is credited under CGST Section 9(4).
                      </p>
                    </div>
                  ) : (
                    Object.entries(rateBuckets).map(([rateStr, bucket]) => {
                      const rate = Number(rateStr);
                      const halfRate = rate / 2;
                      return (
                        <div key={rateStr} className="p-2 bg-surface/50 border border-border/50 rounded-lg space-y-1">
                          <div className="flex justify-between text-textSecondary font-medium">
                            <span>Items @ {rate}% Tax Rate:</span>
                            <span className="font-mono text-textPrimary">Taxable: {formatCurrency(bucket.taxable)}</span>
                          </div>
                          {isIntraState ? (
                            <div className="flex justify-between text-emerald-700 text-[11px]">
                              <span>CGST ({halfRate}%): {formatCurrency(bucket.taxAmount / 2)}</span>
                              <span>SGST ({halfRate}%): {formatCurrency(bucket.taxAmount / 2)}</span>
                            </div>
                          ) : (
                            <div className="flex justify-between text-amber-700 text-[11px]">
                              <span>IGST ({rate}%):</span>
                              <span>{formatCurrency(bucket.taxAmount)}</span>
                            </div>
                          )}
                        </div>
                      );
                    })
                  )}

                  <div className="flex justify-between text-textPrimary border-t border-border pt-2 text-sm font-bold">
                    <span>Grand Total Invoice Amount:</span>
                    <span className="text-primary font-mono">{formatCurrency(grandTotal)}</span>
                  </div>
                </div>
              </div>

              <div className="flex justify-end gap-3 pt-4 border-t border-border">
                <button type="button" onClick={() => setIsDrawerOpen(false)} className="px-4 py-2 border border-border text-textPrimary text-sm rounded-lg hover:bg-surface">
                  Cancel
                </button>
                <button type="submit" disabled={submitting || scanUploading} className="px-6 py-2 bg-gold-gradient text-background font-semibold text-sm rounded-lg hover:opacity-90 disabled:opacity-50">
                  {submitting ? 'Saving...' : scanUploading ? 'Uploading scan…' : (editingInvoiceId ? 'Reverse & Re-post Amended Bill' : 'Record Purchase Invoice')}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* Detailed Purchase Voucher Print Modal */}
      {isViewModalOpen && selectedInvoice && (
        <div className="fixed inset-0 z-50 bg-black/80 backdrop-blur-sm flex items-center justify-center p-4 overflow-y-auto">
          <div id="printable-voucher" className="printable-area bg-white text-black rounded-xl max-w-4xl w-full p-8 space-y-6 shadow-2xl relative">
            <div className="flex justify-between items-center border-b border-gray-200 pb-4 print:hidden">
              <div>
                <h3 className="text-xl font-bold text-gray-900 uppercase tracking-wide">STATUTORY PURCHASE VOUCHER / INWARD BILL</h3>
                <p className="text-xs text-gray-500">Issued under CGST Rule 56(4) — Commodity Inward & ITC Register</p>
              </div>
              <div className="flex gap-2">
                <button 
                  onClick={() => {
                    const { generatePurchaseVoucherPDF } = require('@/lib/vectorPdfEngine');
                    generatePurchaseVoucherPDF(selectedInvoice, 'download', company);
                  }}
                  className="px-4 py-2 bg-primary text-black font-bold text-xs uppercase rounded hover:bg-primary/90 transition-colors flex items-center gap-2 shadow-sm"
                >
                  <Printer className="w-4 h-4" /> Download Vector PDF
                </button>
                <button onClick={() => setIsViewModalOpen(false)} className="text-gray-500 hover:text-black">
                  <X className="w-6 h-6" />
                </button>
              </div>
            </div>

            {/* Header Voucher Box */}
            <div className="grid grid-cols-2 gap-6 border border-gray-300 p-4 rounded-lg bg-gray-50 text-xs">
              <div className="space-y-1">
                {/* The buyer named here is the person claiming the input tax
                    credit on this document. It was a hardcoded literal -- a
                    different legal entity, an address in Sitapura, state 08 --
                    regardless of which company was signed in. */}
                <p className="font-bold text-gray-900 text-sm">
                  {company?.legal_name || company?.name || '— COMPANY NOT CONFIGURED —'}
                </p>
                {addressLine(company) && <p className="text-gray-600">{addressLine(company)}</p>}
                <p className="text-gray-700">
                  {company?.gstin && (<><strong>GSTIN:</strong> <span className="font-mono">{company.gstin}</span> | </>)}
                  <strong>State Code:</strong> {stateLabel(company) || '—'} | <strong>HSN Chapter:</strong> 71 (Precious Metals & Gems)
                </p>
              </div>
              <div className="space-y-1 text-right">
                <p className="text-gray-800"><strong>Bill No:</strong> <span className="font-mono font-bold text-gray-900">{selectedInvoice.bill_no}</span>
                  {selectedInvoice.status === 'Amended' && <span className="ml-2 text-[10px] font-bold text-amber-700 uppercase">Amended — superseded by {selectedInvoice.amended_by_bill_no || '—'}</span>}
                  {selectedInvoice.status === 'Cancelled' && <span className="ml-2 text-[10px] font-bold text-red-700 uppercase">Cancelled</span>}
                </p>
                {selectedInvoice.amends_bill_no && (
                  <p className="text-gray-700 text-[11px]"><strong>Amends:</strong> <span className="font-mono">{selectedInvoice.amends_bill_no}</span> (reversed and re-posted)</p>
                )}
                {Array.isArray(selectedInvoice.chain) && selectedInvoice.chain.length > 1 && (
                  <p className="text-gray-700 text-[11px]">
                    <strong>Chain:</strong>{' '}
                    {selectedInvoice.chain.map((c: any, i: number) => (
                      <span key={c.id}>
                        {i > 0 && ' → '}
                        <span className={`font-mono ${c.id === selectedInvoice.id ? 'font-bold text-gray-900' : ''}`}>{c.bill_no}</span>
                        <span className="text-gray-500"> ({c.status}, {formatCurrency(Number(c.grand_total || 0))})</span>
                      </span>
                    ))}
                  </p>
                )}
                <p className="text-gray-800"><strong>Vendor Inv No:</strong> <span className="font-mono text-gray-900">{selectedInvoice.vendor_inv_no}</span></p>
                <p className="text-gray-800"><strong>Vendor Inv Date:</strong> <span className="font-mono text-gray-900">{selectedInvoice.vendor_invoice_date || selectedInvoice.bill_date}</span></p>
                <p className="text-gray-800"><strong>Posting Date:</strong> {selectedInvoice.bill_date}</p>
                <p className="text-gray-800"><strong>Place of Supply:</strong> {selectedInvoice.place_of_supply || '—'}</p>
              </div>
            </div>

            {/* Vendor Box */}
            <div className="border border-gray-300 p-4 rounded-lg bg-gray-50 text-xs space-y-1">
              <p className="font-bold text-gray-700 uppercase tracking-wider text-[10px]">VENDOR / SUPPLIER (SUNDRY CREDITORS)</p>
              <p className="font-bold text-gray-900 text-sm">{selectedInvoice.vendor_name || '—'}</p>
              {/* No invented address: "Main Bazaar, Jaipur, Rajasthan" was printed for any supplier without one on file. */}
              <p className="text-gray-600">{[selectedInvoice.address_line1, selectedInvoice.city].filter(Boolean).join(', ') || '—'}</p>
              <p className="text-gray-800"><strong>GSTIN:</strong> {selectedInvoice.vendor_gstin || 'Unregistered / Exempt'}</p>
            </div>

            {/* Vendor Bill Scan Attachment Display */}
            {attachmentId(selectedInvoice.attachment_url) && (
              <div className="border border-gray-300 p-4 rounded-lg bg-gray-50 flex items-center justify-between gap-3 print:hidden">
                <p className="font-bold text-gray-800 text-xs flex items-center gap-1.5">
                  <FileImage className="w-4 h-4 text-primary" /> Vendor bill scan on file
                </p>
                <button
                  type="button"
                  onClick={() => viewScan(selectedInvoice.attachment_url)}
                  disabled={openingScanId !== null}
                  className="px-3 py-1.5 border border-gray-300 rounded text-xs font-medium text-gray-900 bg-white hover:bg-gray-100 flex items-center gap-1.5 disabled:opacity-50"
                >
                  <Eye className="w-3.5 h-3.5" /> {openingScanId ? 'Opening…' : 'View scan'}
                </button>
              </div>
            )}

            {/* Itemized Table */}
            <table className="w-full text-left text-xs border border-gray-300">
              <thead className="bg-gray-100 text-gray-800 border-b border-gray-300">
                <tr>
                  <th className="p-2 border-r border-gray-300">#</th>
                  <th className="p-2 border-r border-gray-300">Item Description</th>
                  <th className="p-2 border-r border-gray-300 text-center">HSN/SAC</th>
                  <th className="p-2 border-r border-gray-300 text-center">GST Rate</th>
                  <th className="p-2 border-r border-gray-300 text-right">Qty / Wt</th>
                  <th className="p-2 border-r border-gray-300 text-right">Rate (₹)</th>
                  <th className="p-2 text-right">Taxable Amount (₹)</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-gray-300">
                {(selectedInvoice.items || []).map((item: any, idx: number) => (
                  <tr key={idx}>
                    <td className="p-2 border-r border-gray-300 text-center">{idx + 1}</td>
                    <td className="p-2 border-r border-gray-300 font-medium text-gray-900">{item.material_name || item.description || 'Stock Material Item'}</td>
                    <td className="p-2 border-r border-gray-300 text-center font-mono">{item.hsn_sac_code || '71131910'}</td>
                    <td className="p-2 border-r border-gray-300 text-center font-mono font-bold">{item.gst_rate || 3}%</td>
                    <td className="p-2 border-r border-gray-300 text-right">{item.net_weight > 0 ? `${item.net_weight} ${item.unit || 'gm'}` : `${item.quantity || 1.0} ${item.unit || 'pcs'}`}</td>
                    <td className="p-2 border-r border-gray-300 text-right">{formatCurrency(item.rate || 0)}</td>
                    <td className="p-2 text-right font-medium text-gray-900">{formatCurrency(item.material_value || item.amount || 0)}</td>
                  </tr>
                ))}
              </tbody>
            </table>

            {/* Totals & Tax Summary */}
            <div className="flex justify-end text-xs">
              <div className="w-80 border border-gray-300 rounded-lg p-4 space-y-2 bg-gray-50">
                <div className="flex justify-between text-gray-700">
                  <span>Subtotal Value:</span>
                  <span className="font-semibold text-gray-900">{formatCurrency(selectedInvoice.subtotal_value || 0)}</span>
                </div>
                {selectedInvoice.place_of_supply && selectedInvoice.place_of_supply !== '08' ? (
                  <div className="flex justify-between text-gray-700">
                    <span>IGST Input Tax:</span>
                    <span className="font-semibold text-gray-900">{formatCurrency(selectedInvoice.igst_amount || selectedInvoice.total_gst || 0)}</span>
                  </div>
                ) : (
                  <>
                    <div className="flex justify-between text-gray-700">
                      <span>CGST Input Tax:</span>
                      <span className="font-semibold text-gray-900">{formatCurrency(selectedInvoice.cgst_amount || (selectedInvoice.total_gst ? selectedInvoice.total_gst / 2 : 0))}</span>
                    </div>
                    <div className="flex justify-between text-gray-700">
                      <span>SGST Input Tax:</span>
                      <span className="font-semibold text-gray-900">{formatCurrency(selectedInvoice.sgst_amount || (selectedInvoice.total_gst ? selectedInvoice.total_gst / 2 : 0))}</span>
                    </div>
                  </>
                )}
                <div className="border-t border-gray-300 pt-2 flex justify-between font-bold text-sm text-gray-900">
                  <span>{Number(selectedInvoice.tds_amount) > 0 ? 'Bill Total:' : 'Grand Total Payable:'}</span>
                  <span className="text-primary">{formatCurrency(selectedInvoice.grand_total || 0)}</span>
                </div>
                {Number(selectedInvoice.tds_amount) > 0 && (
                  <>
                    <div className="flex justify-between text-gray-700">
                      <span>Less TDS u/s {selectedInvoice.tds_section || '194Q'} @ {Number(selectedInvoice.tds_rate || 0)}% on {formatCurrency(selectedInvoice.tds_base || 0)}:</span>
                      <span className="font-semibold text-gray-900">− {formatCurrency(selectedInvoice.tds_amount)}</span>
                    </div>
                    <div className="border-t border-gray-300 pt-2 flex justify-between font-bold text-sm text-gray-900">
                      <span>Net Payable to Supplier:</span>
                      <span className="text-primary">{formatCurrency(Number(selectedInvoice.grand_total || 0) - Number(selectedInvoice.tds_amount || 0))}</span>
                    </div>
                  </>
                )}
              </div>
            </div>

            {/* Footer Signatory */}
            <div className="border-t border-gray-300 pt-6 flex justify-between items-end text-xs text-gray-600">
              <div>
                <p>1. Inward stock verified against physical weighment & assay.</p>
                <p>2. ITC claimed under CGST Section 16(2).</p>
              </div>
              <div className="text-center">
                <div className="h-12"></div>
                <p className="font-bold text-gray-900">Authorized Signatory</p>
                <p className="text-[10px] text-gray-500">For {company?.legal_name || company?.name || "—"}</p>
              </div>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
