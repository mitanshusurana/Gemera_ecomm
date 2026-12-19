'use client';

import { useState, useEffect } from 'react';
import { Save, Plus, Trash2, Loader2 } from 'lucide-react';
import { formatCurrency, errorText } from '@/lib/utils';

import { apiClient, vouchersApi } from '@/lib/api';
import { today } from '@/lib/fiscal';

export default function JournalVoucherPage() {
  const [rows, setRows] = useState([{ id: 1, type: 'Dr', account: '', amount: '', remarks: '' }, { id: 2, type: 'Cr', account: '', amount: '', remarks: '' }]);
  const [date, setDate] = useState(today());
  const [narration, setNarration] = useState('');

  const [accounts, setAccounts] = useState<any[]>([]);
  const [isLoadingAccounts, setIsLoadingAccounts] = useState(true);
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [error, setError] = useState('');
  const [success, setSuccess] = useState('');


  useEffect(() => {
    const loadAccounts = async () => {
      setIsLoadingAccounts(true);
      try {
        const res = await apiClient.get('/accounting/accounts', { params: { limit: 1000 } });
        const accs = Array.isArray(res.data) ? res.data : res.data?.accounts || res.data?.data || [];
        setAccounts(accs);
      } catch (err) {
        console.error('Failed to load accounts:', err);
      } finally {
        setIsLoadingAccounts(false);
      }
    };

    loadAccounts();
  }, []);

  const addRow = () => {
    setRows([...rows, { id: Date.now(), type: 'Dr', account: '', amount: '', remarks: '' }]);
  };

  const removeRow = (id: number) => {
    if (rows.length > 2) {
      setRows(rows.filter(r => r.id !== id));
    }
  };

  // Totals are summed and compared in integer paise: in floating point
  // 0.1 + 0.2 !== 0.3, and a balanced voucher must not be refused for a
  // rounding artefact. toFixed(6) first so 1.005 * 100 (100.49999...) rounds
  // half-up to 101 paise, as the API's Decimal rounding does.
  const paise = (v: string) => Math.round(Number((Number(v || 0) * 100).toFixed(6)));
  const drPaise = rows.filter(r => r.type === 'Dr').reduce((sum, r) => sum + paise(r.amount), 0);
  const crPaise = rows.filter(r => r.type === 'Cr').reduce((sum, r) => sum + paise(r.amount), 0);
  const diffPaise = drPaise - crPaise;
  const totalDr = drPaise / 100;
  const totalCr = crPaise / 100;
  const diff = diffPaise / 100;
  // What is sent is the paise figure the check above used, as an exact string.
  const rupees = (v: string) => (paise(v) / 100).toFixed(2);
  const incomplete = rows.some(r => !r.account || !(paise(r.amount) > 0));

  const handleSubmit = async () => {
    if (diffPaise !== 0 || drPaise === 0) return;
    if (incomplete) {
      setError('Every line needs an account and an amount greater than zero.');
      return;
    }
    setIsSubmitting(true);
    setError('');
    setSuccess('');

    try {
      const res = await vouchersApi.createJournal({
        date,
        narration,
        reason: 'Manual Journal Entry',
        lines: rows.map(r => ({
          account_id: r.account,
          debit: r.type === 'Dr' ? rupees(r.amount) : 0,
          credit: r.type === 'Cr' ? rupees(r.amount) : 0,
          remarks: r.remarks
        }))
      });

      if (res.data) {
        setSuccess(`Journal entry posted! Voucher No: ${res.data.voucher_no || 'Created'}`);
        setRows([{ id: Date.now(), type: 'Dr', account: '', amount: '', remarks: '' }, { id: Date.now() + 1, type: 'Cr', account: '', amount: '', remarks: '' }]);
        setNarration('');
      }
    } catch (e: any) {
      console.error(e);
      setError(errorText(e, 'Failed to post journal entry'));
    } finally {
      setIsSubmitting(false);
    }
  };

  return (
    <div className="space-y-6 max-w-5xl">
      <div className="flex items-center justify-between">
        <div>
          <h1 className="text-3xl font-playfair font-bold text-textPrimary">Journal Entry</h1>
          <p className="text-textSecondary mt-1">Auto-generated Voucher Number (Journal)</p>
        </div>
      </div>

      {error && (
        <div className="p-4 bg-rose-500/10 border border-rose-500/30 rounded-xl text-rose-700 text-sm">
          {error}
        </div>
      )}

      {success && (
        <div className="p-4 bg-emerald-500/10 border border-emerald-500/30 rounded-xl text-emerald-700 text-sm font-semibold">
          {success}
        </div>
      )}

      <div className="glass-card p-6 space-y-6">
        <div className="grid grid-cols-1 md:grid-cols-2 gap-6">
          <div>
            <label className="block text-sm text-textSecondary mb-1">Date</label>
            <input type="date" className="w-full bg-background border border-border rounded-md px-3 py-2 text-textPrimary h-[38px]" value={date} onChange={(e) => setDate(e.target.value)} />
          </div>
          <div>
            <label className="block text-sm text-textSecondary mb-1">Narration (Global)</label>
            <input type="text" className="w-full bg-background border border-border rounded-md px-3 py-2 text-textPrimary h-[38px]" placeholder="Being..." value={narration} onChange={(e) => setNarration(e.target.value)} />
          </div>
        </div>

        <div className="mt-6">
          <table className="w-full text-left text-sm">
            <thead className="text-textSecondary border-b border-border">
              <tr>
                <th className="pb-3 font-medium w-[80px]">Dr/Cr</th>
                <th className="pb-3 font-medium">Account</th>
                <th className="pb-3 font-medium text-right w-[150px]">Amount (₹)</th>
                <th className="pb-3 font-medium w-[200px]">Remarks</th>
                <th className="pb-3 font-medium w-[50px]"></th>
              </tr>
            </thead>
            <tbody className="divide-y divide-border">
              {rows.map((row, index) => (
                <tr key={row.id}>
                  <td className="py-3">
                    <select 
                      className="w-full bg-background border border-border rounded-md px-2 py-2 text-textPrimary h-[38px]"
                      value={row.type}
                      onChange={(e) => {
                        const newRows = [...rows];
                        newRows[index].type = e.target.value;
                        setRows(newRows);
                      }}
                    >
                      <option value="Dr">Dr</option>
                      <option value="Cr">Cr</option>
                    </select>
                  </td>
                  <td className="py-3 px-2">
                    <select 
                      className="w-full bg-background border border-border rounded-md px-3 py-2 text-textPrimary h-[38px]"
                      value={row.account}
                      onChange={(e) => {
                        const newRows = [...rows];
                        newRows[index].account = e.target.value;
                        setRows(newRows);
                      }}
                      disabled={isLoadingAccounts}
                    >
                      <option value="">Select Ledger Account...</option>
                      {isLoadingAccounts ? (
                        <option>Loading...</option>
                      ) : (
                        accounts.map(acc => (
                          <option key={acc.id} value={acc.id}>{acc.name} {acc.code ? `(${acc.code})` : ''}</option>
                        ))
                      )}
                    </select>
                  </td>
                  <td className="py-3 px-2">
                    <input 
                      type="number" 
                      className="w-full bg-background border border-border rounded-md px-3 py-2 text-textPrimary h-[38px] text-right" 
                      placeholder="0.00"
                      value={row.amount}
                      onChange={(e) => {
                        const newRows = [...rows];
                        newRows[index].amount = e.target.value;
                        setRows(newRows);
                      }}
                    />
                  </td>
                  <td className="py-3 px-2">
                    <input 
                      type="text" 
                      className="w-full bg-background border border-border rounded-md px-3 py-2 text-textPrimary h-[38px]" 
                      placeholder="Optional remarks" 
                      value={row.remarks}
                      onChange={(e) => {
                        const newRows = [...rows];
                        newRows[index].remarks = e.target.value;
                        setRows(newRows);
                      }}
                    />
                  </td>
                  <td className="py-3 text-right">
                    <button onClick={() => removeRow(row.id)} className="p-2 text-textSecondary hover:text-danger rounded-md hover:bg-black/5">
                      <Trash2 className="w-4 h-4" />
                    </button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
          
          <button onClick={addRow} className="mt-3 flex items-center gap-2 text-sm text-primary hover:text-primary/80">
            <Plus className="w-4 h-4" />
            Add Row
          </button>
        </div>

        <div className="mt-6 p-4 bg-background border border-border rounded-lg flex justify-between items-center text-sm">
          <div className="text-textSecondary">Totals</div>
          <div className="flex gap-8 text-textPrimary font-medium">
            <div className="flex gap-4">
              <span className="text-textSecondary">Dr:</span>
              <span>{formatCurrency(totalDr)}</span>
            </div>
            <div className="flex gap-4">
              <span className="text-textSecondary">Cr:</span>
              <span>{formatCurrency(totalCr)}</span>
            </div>
            <div className={`flex gap-4 ${diffPaise === 0 ? 'text-success' : 'text-danger'}`}>
              <span className="text-textSecondary">Diff:</span>
              <span>{formatCurrency(Math.abs(diff))}</span>
            </div>
          </div>
        </div>

        <div className="flex justify-end gap-3 mt-8">
          <button 
            type="button"
            onClick={() => {
              setRows([{ id: 1, type: 'Dr', account: '', amount: '', remarks: '' }, { id: 2, type: 'Cr', account: '', amount: '', remarks: '' }]);
              setNarration('');
              setError('');
            }}
            className="px-4 py-2 border border-border rounded-md text-textPrimary hover:bg-black/5"
          >
            Reset
          </button>
          <button 
            disabled={diffPaise !== 0 || drPaise === 0 || isSubmitting}
            onClick={handleSubmit}
            className="flex items-center gap-2 px-4 py-2 bg-primary text-black rounded-md font-medium hover:bg-primary/90 disabled:opacity-50 disabled:cursor-not-allowed"
          >
            {isSubmitting ? <Loader2 className="w-4 h-4 animate-spin" /> : <Save className="w-4 h-4" />}
            {isSubmitting ? 'Posting...' : 'Post Journal'}
          </button>
        </div>
      </div>
    </div>
  );
}
