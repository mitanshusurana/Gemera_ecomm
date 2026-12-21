"""Generate docs/database/erp-db.md from the ERP's migration SQL.

Usage (from the repository root):  python scripts/docs/erp_db.py
Needs the `pglast` package (the ERP tests use it too): pip install pglast

Alembic owns the ERP schema. Every migration under projects/erp-backend/migrations/versions has a
SQL twin under migrations/sql. This script replays those SQL files in order (CREATE TABLE, ALTER
TABLE, COMMENT, DROP, RENAME) and writes the schema that results. Run it again after adding a
migration. Pass --list to print the table names only.
"""
import re
import sys
from pathlib import Path

import pglast
from pglast import enums
from pglast.stream import RawStream

ROOT = Path(__file__).resolve().parents[2]
SQL_DIR = ROOT / "projects/erp-backend/migrations/sql"
OUT = ROOT / "docs/database/erp-db.md"

DOMAINS = [
    ("Company, users and access", "Who may sign in, to which company, and the counters that number its documents.",
     ["companies", "users", "session_logs", "document_counters"]),
    ("Chart of accounts and the ledger", "Double-entry books: account groups, accounts, journals, years and budgets.",
     ["account_groups", "accounts", "journal_entries", "journal_entry_lines", "fiscal_years", "cost_centers", "budgets"]),
    ("Parties", "Customers, suppliers and karigars (craftsmen who do job work), in one table.",
     ["parties"]),
    ("Items and inventory", "What is held in stock, where, in which batch, and at what cost.",
     ["materials", "products", "units_of_measure", "stock_locations", "stock_batches", "stock_ledger_entries",
      "bom_headers", "bom_lines"]),
    ("Sales", "Estimates and orders, invoices, credit notes, approval memos and recurring invoices.",
     ["order_documents", "order_document_lines", "sales_invoices", "sales_invoice_lines", "credit_notes",
      "approval_memos", "approval_memo_lines", "recurring_profiles"]),
    ("Purchases and expenses", "Supplier bills, debit notes and expenses.",
     ["purchase_invoices", "purchase_invoice_lines", "expenses", "document_attachments"]),
    ("Payments and banking", "Money received and paid, imported bank statements and their reconciliation.",
     ["bank_statement_lines", "bank_rules", "reconciliation_matches"]),
    ("Job work and manufacturing", "Metal and stones sent to karigars, pieces received back, and production runs.",
     ["job_work_challans", "job_work_challan_lines", "job_work_receipts", "job_work_receipt_lines",
      "production_orders", "production_consumption_entries", "production_output_entries",
      "production_wastage_entries"]),
    ("Tax and compliance", "GST registers, GSTR-2B matching, e-invoices, and TDS and TCS.",
     ["gst_output_tax_register", "itc_register", "rcm_liability_register", "gstr2b_entries", "einvoice_documents",
      "einvoice_log", "tds_tcs_register"]),
    ("Audit and mail", "The hash-chained audit trail and the log of e-mail sent.",
     ["audit_log", "email_log"]),
]


def sql(node):
    try:
        return RawStream()(node)
    except Exception:
        return "?"


def rel_name(rv):
    return rv.relname


def col_from_def(cd):
    col = {"name": cd.colname, "type": sql(cd.typeName) if cd.typeName else "", "notes": [], "fk": None}
    for c in cd.constraints or ():
        t = c.contype
        if t == enums.ConstrType.CONSTR_NOTNULL:
            col["notes"].append("Required")
        elif t == enums.ConstrType.CONSTR_PRIMARY:
            col["notes"].append("Primary key")
        elif t == enums.ConstrType.CONSTR_UNIQUE:
            col["notes"].append("Unique")
        elif t == enums.ConstrType.CONSTR_DEFAULT and c.raw_expr is not None:
            col["notes"].append("Default " + short(sql(c.raw_expr), 40))
        elif t == enums.ConstrType.CONSTR_FOREIGN:
            col["fk"] = c.pktable.relname
        elif t == enums.ConstrType.CONSTR_CHECK and c.raw_expr is not None:
            col["notes"].append("Check: " + short(sql(c.raw_expr), 150))
        elif t == enums.ConstrType.CONSTR_GENERATED and c.raw_expr is not None:
            col["notes"].append("Computed: " + short(sql(c.raw_expr), 80))
    return col


def short(text, n):
    text = re.sub(r"\s+", " ", text).replace("caratloop.", "").replace("public.", "")
    text = re.sub(r"CAST\(('(?:[^']|'')*'|-?[\d.]+) AS [\w ]+(?:\([\d, ]+\))?\)", r"\1", text)
    text = re.sub(r"CAST\((\w+) AS text\) = ANY\(CAST\(ARRAY\[(.*?)\] AS text\[\]\)\)", r"\1 IN (\2)", text)
    text = re.sub(r"CAST\((\w+) AS text\)", r"\1", text)
    return text if len(text) <= n else text[: n - 3] + "..."


def names(nodes):
    return [getattr(n, "sval", None) or str(n) for n in (nodes or ())]


def apply_constraint(table, c):
    t = c.contype
    keys = names(c.keys) if c.keys else []
    if t == enums.ConstrType.CONSTR_PRIMARY:
        for k in keys:
            if k in table["cols"] and "Primary key" not in table["cols"][k]["notes"]:
                table["cols"][k]["notes"].insert(0, "Primary key")
    elif t == enums.ConstrType.CONSTR_UNIQUE:
        if len(keys) == 1 and keys[0] in table["cols"]:
            if "Unique" not in table["cols"][keys[0]]["notes"]:
                table["cols"][keys[0]]["notes"].append("Unique")
        elif keys:
            table["rules"].append("Unique together: " + ", ".join("`%s`" % k for k in keys))
    elif t == enums.ConstrType.CONSTR_FOREIGN:
        cols = names(c.fk_attrs)
        if len(cols) == 1 and cols[0] in table["cols"]:
            table["cols"][cols[0]]["fk"] = c.pktable.relname
    elif t == enums.ConstrType.CONSTR_CHECK and c.raw_expr is not None:
        table["checks"][c.conname or "check_%d" % len(table["checks"])] = short(sql(c.raw_expr), 220)


def replay():
    tables, opaque = {}, 0
    for path in sorted(SQL_DIR.glob("*.sql")):
        text = path.read_text(encoding="utf-8")
        for raw in pglast.parse_sql(text):
            st = raw.stmt
            kind = type(st).__name__
            if kind == "CreateStmt":
                name = rel_name(st.relation)
                if name in tables and st.if_not_exists:
                    continue
                table = {"cols": {}, "rules": [], "checks": {}, "comment": "", "since": path.name[:4]}
                for el in st.tableElts or ():
                    if type(el).__name__ == "ColumnDef":
                        table["cols"][el.colname] = col_from_def(el)
                for el in st.tableElts or ():
                    if type(el).__name__ == "Constraint":
                        apply_constraint(table, el)
                tables[name] = table
            elif kind == "AlterTableStmt":
                name = rel_name(st.relation)
                table = tables.get(name)
                if table is None:
                    continue
                for cmd in st.cmds or ():
                    sub = cmd.subtype
                    if sub == enums.AlterTableType.AT_AddColumn:
                        if cmd.def_.colname not in table["cols"]:
                            col = col_from_def(cmd.def_)
                            col["since"] = path.name[:4]
                            table["cols"][cmd.def_.colname] = col
                    elif sub == enums.AlterTableType.AT_DropColumn:
                        table["cols"].pop(cmd.name, None)
                    elif sub == enums.AlterTableType.AT_AddConstraint:
                        apply_constraint(table, cmd.def_)
                    elif sub == enums.AlterTableType.AT_DropConstraint:
                        table["checks"].pop(cmd.name, None)
                    elif sub == enums.AlterTableType.AT_SetNotNull and cmd.name in table["cols"]:
                        if "Required" not in table["cols"][cmd.name]["notes"]:
                            table["cols"][cmd.name]["notes"].append("Required")
                    elif sub == enums.AlterTableType.AT_DropNotNull and cmd.name in table["cols"]:
                        table["cols"][cmd.name]["notes"] = [n for n in table["cols"][cmd.name]["notes"] if n != "Required"]
                    elif sub == enums.AlterTableType.AT_AlterColumnType and cmd.name in table["cols"]:
                        table["cols"][cmd.name]["type"] = sql(cmd.def_.typeName)
            elif kind == "RenameStmt":
                if st.renameType == enums.ObjectType.OBJECT_TABLE and rel_name(st.relation) in tables:
                    tables[st.newname] = tables.pop(rel_name(st.relation))
                elif st.renameType == enums.ObjectType.OBJECT_COLUMN and rel_name(st.relation) in tables:
                    cols = tables[rel_name(st.relation)]["cols"]
                    if st.subname in cols:
                        cols[st.newname] = cols.pop(st.subname)
                        cols[st.newname]["name"] = st.newname
            elif kind == "DropStmt" and st.removeType == enums.ObjectType.OBJECT_TABLE:
                for obj in st.objects or ():
                    tables.pop(names(obj)[-1], None)
            elif kind == "CommentStmt":
                parts = names(st.object) if isinstance(st.object, tuple) else []
                if st.objtype == enums.ObjectType.OBJECT_TABLE and parts and parts[-1] in tables:
                    tables[parts[-1]]["comment"] = st.comment or ""
                elif st.objtype == enums.ObjectType.OBJECT_COLUMN and len(parts) >= 2 and parts[-2] in tables:
                    col = tables[parts[-2]]["cols"].get(parts[-1])
                    if col is not None:
                        col["comment"] = st.comment or ""
            elif kind == "DoStmt":
                opaque += 1
        # A DO block that drops a table when it is empty (0020) still removes it
        # from the design: the drop is written as EXECUTE 'DROP TABLE caratloop.x'.
        dropped = re.findall(r"EXECUTE\s+'DROP TABLE (?:IF EXISTS )?caratloop\.(\w+)'", text)
        for name in dropped:
            tables.pop(name, None)
        if dropped:
            opaque -= 1
    return tables, opaque


def mermaid(group, tables):
    lines = ["```mermaid", "erDiagram"]
    seen, used = set(), set()
    for t in group:
        for col in tables[t]["cols"].values():
            parent = col["fk"]
            if parent and (parent, t, col["name"]) not in seen and parent not in ("companies", "users"):
                seen.add((parent, t, col["name"]))
                used.update((parent, t))
                lines.append("    %s ||--o{ %s : %s" % (parent.upper(), t.upper(), col["name"]))
    for t in group:
        if t not in used:
            lines.append("    %s" % t.upper())
    lines.append("```")
    return "\n".join(lines)


def main():
    tables, opaque = replay()
    if "--list" in sys.argv:
        print("\n".join(sorted(tables)))
        return
    assigned = {}
    for title, _, wanted in DOMAINS:
        for t in wanted:
            if t in tables:
                assigned[t] = title
    leftover = sorted(set(tables) - set(assigned))
    if leftover:
        sys.exit("Tables not assigned to a domain in DOMAINS: " + ", ".join(leftover))
    out = ["# ERP database design\n"]
    out.append("> Generated by `scripts/docs/erp_db.py` by replaying the SQL in\n"
               "> `projects/erp-backend/migrations/sql` in order. Do not edit by hand; add a migration, then run the\n"
               "> script again.\n")
    out.append("The ERP keeps its books in its own PostgreSQL database, in the schema `caratloop`. Alembic owns the\n"
               "schema: every change is a numbered migration under\n"
               "[`migrations/versions`](../../projects/erp-backend/migrations/versions) with the same change as plain SQL\n"
               "under [`migrations/sql`](../../projects/erp-backend/migrations/sql). An applied migration is never edited.\n")
    out.append("Conventions:\n")
    out.append("- Almost every table carries `company_id`, so one database can hold several companies. Links to\n"
               "  `companies` and `users` are left out of the diagrams to keep them readable.\n"
               "- Money and weights are `numeric`; the application uses Decimal throughout, never floating point.\n"
               "- Status and type columns are text guarded by CHECK constraints. The allowed values are listed under\n"
               "  each table, and `tests/test_check_constraint_vocabularies.py` keeps the code in step with them.\n"
               "- Every posting to `journal_lines` must balance; `tests/test_ledger_invariant.py` guards that.\n")
    out.append("%d tables are described here, in %d groups. \"Since\" is the migration that added a column after the\n"
               "table was first created.\n" % (len(tables), len([d for d in DOMAINS if any(t in tables for t in d[2])])))
    out.append("| Group | Tables |\n|---|---|")
    for title, _, wanted in DOMAINS:
        group = [t for t in wanted if t in tables]
        if group:
            anchor = re.sub(r"[^a-z0-9 -]", "", title.lower()).replace(" ", "-")
            out.append("| [%s](#%s) | %s |" % (title, anchor, ", ".join("`%s`" % t for t in group)))
    out.append("")
    for title, blurb, wanted in DOMAINS:
        group = [t for t in wanted if t in tables]
        if not group:
            continue
        out.append("## %s\n\n%s\n" % (title, blurb))
        out.append(mermaid(group, tables) + "\n")
        for t in group:
            table = tables[t]
            out.append("### `%s`\n" % t)
            if table["comment"]:
                out.append(short(table["comment"], 400) + "\n")
            out.append("First created in migration %s.\n" % table["since"])
            out.append("| Column | Type | Notes |\n|---|---|---|")
            for col in table["cols"].values():
                notes = list(col["notes"])
                if col["fk"]:
                    notes.insert(0, "Link to `%s`" % col["fk"])
                if col.get("since"):
                    notes.append("Since %s" % col["since"])
                if col.get("comment"):
                    notes.append(short(col["comment"], 200))
                out.append("| `%s` | %s | %s |" % (col["name"], col["type"].replace("pg_catalog.", "").replace("|", "\\|"),
                                                  ". ".join(notes).replace("|", "\\|")))
            out.append("")
            if table["rules"] or table["checks"]:
                out.append("Rules:\n")
                for rule in table["rules"]:
                    out.append("- " + rule)
                for cname, expr in sorted(table["checks"].items()):
                    out.append("- `%s`: `%s`" % (cname, expr.replace("`", "'")))
                out.append("")
    if opaque:
        out.append("## Not shown\n\n%d `DO` blocks in the migrations run procedural SQL that this script does not read. "
                   "They seed data or apply changes conditionally; check the migration file when a column here looks "
                   "out of date.\n" % opaque)
    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text("\n".join(out).rstrip() + "\n", encoding="utf-8", newline="\n")
    print("wrote %s: %d tables, %d DO blocks not read" % (OUT.relative_to(ROOT), len(tables), opaque))


if __name__ == "__main__":
    main()
