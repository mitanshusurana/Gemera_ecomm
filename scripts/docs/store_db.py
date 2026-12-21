"""Generate docs/database/store-db.md from the store API's JPA entities.

Usage (from the repository root):  python scripts/docs/store_db.py

The store database has no migration files: Hibernate creates and alters tables from the
entity classes (ddl-auto=update). This script reads those classes, so the document shows
the schema the code asks for. Run it again after changing an entity.
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
ENTITY_DIR = ROOT / "projects/store-api/src/main/java/com/jewelry/backend/entity"
OUT = ROOT / "docs/database/store-db.md"

DOMAINS = [
    ("Catalogue", "What is for sale, what customers say about it, and the buying guides.",
     ["Product", "Category", "MetalDetail", "StoneDetail", "Certificate", "Review", "UserProductView", "StockNotification",
      "JournalArticle"]),
    ("Customers and accounts", "People who sign in, their addresses, sessions, saved items and loyalty points.",
     ["User", "Address", "RefreshToken", "Wishlist", "LoyaltyTransaction"]),
    ("Cart, orders and invoices", "From basket to tax invoice.",
     ["Cart", "CartItem", "Coupon", "Order", "OrderItem", "Invoice", "InvoiceLine", "InvoiceSequence"]),
    ("Returns, exchange and repairs", "What happens after a sale, and the old-gold exchange and repair counters.",
     ["ReturnRequest", "ReturnLine", "ReturnSequence", "ExchangeRequest", "ExchangeRequestEvent", "ExchangeSequence",
      "RepairJob", "RepairJobEvent", "RepairSequence"]),
    ("Gift cards and savings plans", "Stored value a customer holds with the shop.",
     ["GiftCard", "TreasureChestAccount", "TreasureInstallment"]),
    ("Quotes, enquiries and leads", "Business buyers, custom requests, appointments and the sales pipeline.",
     ["RFQ", "RFQItem", "RFQQuote", "CustomInquiry", "Appointment", "Lead", "SocialPost"]),
    ("Stores and stock", "Where each piece physically is.",
     ["Store", "ProductStock", "StockTransfer", "StockTransferLine", "StockTake", "StockTakeLine", "StockSequence"]),
    ("Pricing", "Daily metal rates that drive jewellery prices.", ["MetalRate"]),
    ("Messages", "E-mail, SMS and WhatsApp sent by the system.",
     ["EmailNotification", "EmailSubscription", "EmailTemplate", "NotificationLog"]),
    ("System", "Settings, the audit trail and the queue of events sent to the ERP.",
     ["GlobalSetting", "AuditLog", "ErpSyncEvent"]),
]

SQL_TYPE = {
    "String": "varchar(255)", "BigDecimal": "numeric", "Integer": "integer", "int": "integer", "Long": "bigint",
    "long": "bigint", "Boolean": "boolean", "boolean": "boolean", "LocalDateTime": "timestamp", "LocalDate": "date",
    "UUID": "uuid", "Double": "double precision", "double": "double precision", "Instant": "timestamp",
    "LocalTime": "time",
}


def snake(name):
    return re.sub(r"(?<=[a-z0-9])([A-Z])", r"_\1", name).lower()


def strip_strings(line):
    return re.sub(r'"(?:\\.|[^"\\])*"', '""', line)


def balanced(text):
    return text.count("(") == text.count(")")


def attr(annotation, key):
    m = re.search(r"\b" + key + r"\s*=\s*\"([^\"]*)\"", annotation)
    if m:
        return m.group(1)
    m = re.search(r"\b" + key + r"\s*=\s*([\w.]+)", annotation)
    return m.group(1) if m else None


def first_sentence(text):
    text = re.sub(r"\s+", " ", text).strip()
    text = re.sub(r"\{@(?:code|link)\s+([^}]*)\}", r"`\1`", text)
    text = re.sub(r"</?\w+[^>]*>", "", text)
    m = re.match(r"(.+?[.!?])(\s|$)", text)
    return (m.group(1) if m else text).strip()


def parse_file(path):
    """Return {className: info} for the top-level class and any nested @Embeddable classes."""
    lines = path.read_text(encoding="utf-8").splitlines()
    classes = {}
    stack = []          # class names by brace depth
    depth = 0
    pending_ann, pending_doc, in_doc, doc_buf = [], "", False, []
    partial = None      # multi-line annotation being collected
    for raw in lines:
        line = raw.strip()
        if in_doc:
            doc_buf.append(re.sub(r"^\*+/?", "", line.replace("*/", "")).strip())
            if "*/" in line:
                in_doc = False
                pending_doc = " ".join(x for x in doc_buf if x)
            continue
        if line.startswith("/**"):
            body = line[3:]
            if "*/" in body:
                pending_doc = body.replace("*/", "").strip()
            else:
                in_doc, doc_buf = True, [body.strip()]
            continue
        if line.startswith("/*"):
            if "*/" not in line:
                in_doc, doc_buf = True, []
            continue
        if line.startswith("//"):
            text = line.lstrip("/ ").strip()
            pending_doc = (pending_doc + " " + text).strip() if pending_ann == [] else pending_doc
            continue
        if partial is not None:
            partial += " " + line
            if balanced(strip_strings(partial)):
                pending_ann.append(partial)
                partial = None
            continue
        if line.startswith("@"):
            if balanced(strip_strings(line)):
                pending_ann.append(line)
            else:
                partial = line
            continue
        code = strip_strings(line)
        m = re.match(r"(?:public\s+|private\s+|protected\s+)?(?:static\s+)?(?:abstract\s+)?(?:final\s+)?(class|enum|interface|record)\s+(\w+)", code)
        if m and "{" in code:
            kind, name = m.group(1), m.group(2)
            info = {"name": name, "kind": kind, "annotations": pending_ann, "doc": pending_doc, "fields": [],
                    "extends": (re.search(r"extends\s+(\w+)", code) or [None, None])[1], "file": path.name,
                    "enum_values": []}
            if kind == "class":
                classes[name] = info
            stack.append((name if kind == "class" else None, depth))
            if kind == "enum":
                inner = code.split("{", 1)[1].split("}")[0]
                classes.setdefault("__enums__", {})[name] = [v.strip() for v in inner.split(",") if re.match(r"^\w+$", v.strip())]
            pending_ann, pending_doc = [], ""
            depth += code.count("{") - code.count("}")
            if code.count("}") and stack and depth <= stack[-1][1]:
                stack.pop()
            continue
        current = stack[-1][0] if stack else None
        at_class_level = bool(stack) and depth == stack[-1][1] + 1
        fm = re.match(r"(?:private|protected|public)?\s*(static\s+)?(final\s+)?([\w.<>,\s\[\]?]+?)\s+(\w+)\s*(=.*)?;\s*(//\s*(.*))?$", line)
        if fm and current and at_class_level and not fm.group(1) and "(" not in fm.group(3):
            comment = (fm.group(7) or "").strip() or pending_doc
            classes[current]["fields"].append({"type": fm.group(3).strip(), "name": fm.group(4),
                                               "annotations": pending_ann, "doc": comment})
            pending_ann, pending_doc = [], ""
        elif code and not code.startswith("}"):
            # a method, constant or anything else: annotations and comments above it are not for a field
            if ";" in code or "{" in code:
                pending_ann, pending_doc = [], ""
        depth += code.count("{") - code.count("}")
        while stack and depth <= stack[-1][1]:
            stack.pop()
    return classes


def load():
    classes, enums = {}, {}
    for path in sorted(ENTITY_DIR.glob("*.java")):
        parsed = parse_file(path)
        enums.update(parsed.pop("__enums__", {}))
        classes.update(parsed)
    return classes, enums


def ann(field, name):
    for a in field["annotations"]:
        if re.match(r"@(?:[\w.]+\.)?" + name + r"\b", a):
            return a
    return None


def table_name(info):
    a = next((x for x in info["annotations"] if x.startswith("@Table")), None)
    return attr(a, "name") if a and attr(a, "name") else snake(info["name"])


def is_entity(info):
    return any(re.match(r"@Entity(\(|$)", a) for a in info["annotations"])


def describe_type(java, enums, field):
    if ann(field, "Enumerated") or java in enums:
        values = enums.get(java, [])
        shown = ", ".join(values[:8]) + (", ..." if len(values) > 8 else "")
        return "varchar", ("One of: " + shown) if values else ""
    col = ann(field, "Column")
    if col and attr(col, "columnDefinition"):
        return attr(col, "columnDefinition").lower(), ""
    if ann(field, "Lob"):
        return "text", ""
    if java == "String" and col and attr(col, "length"):
        return "varchar(%s)" % attr(col, "length"), ""
    return SQL_TYPE.get(java, java), ""


def build(classes, enums):
    entities = {n: c for n, c in classes.items() if is_entity(c)}
    tables, rels, owned = {}, [], {}
    for name, info in entities.items():
        tname = table_name(info)
        cols, children, notes = [], [], []
        if info["extends"] == "BaseEntity":
            cols += [("id", "uuid", "Primary key"), ("created_at", "timestamp", "Set when the row is created"),
                     ("updated_at", "timestamp", "Set on every change")]
        for f in info["fields"]:
            if ann(f, "Transient"):
                continue
            jtype, fname, doc = f["type"], f["name"], first_sentence(f["doc"]) if f["doc"] else ""
            generic = re.match(r"(?:java\.util\.)?(List|Set|Map|Collection)<(.+)>$", jtype)
            base = jtype.split(".")[-1]
            if ann(f, "OneToMany"):
                target = generic.group(2).split(".")[-1] if generic else base
                mapped = attr(ann(f, "OneToMany"), "mappedBy")
                if not mapped and target in entities:
                    jc = ann(f, "JoinColumn")
                    col = attr(jc, "name") if jc else tname + "_" + snake(fname)
                    rels.append((tname, table_name(entities[target]), "one-to-many", col))
                    owned.setdefault(target, []).append((col, "uuid", "Link to `%s`." % tname))
                continue
            if ann(f, "ManyToMany"):
                target = generic.group(2).split(".")[-1] if generic else base
                jt = ann(f, "JoinTable")
                # Hibernate names an unnamed join or collection table after the entity class, not its table.
                children.append((attr(jt, "name") if jt and attr(jt, "name") else snake(name) + "_" + snake(fname),
                                 "Link table to `%s`" % (table_name(entities[target]) if target in entities else target)))
                continue
            if ann(f, "ElementCollection"):
                ct = ann(f, "CollectionTable")
                child = attr(ct, "name") if ct and attr(ct, "name") else snake(name) + "_" + snake(fname)
                inner = generic.group(2).strip() if generic else base
                if inner in classes and not is_entity(classes[inner]):
                    what = "one row per item with: " + ", ".join(snake(x["name"]) for x in classes[inner]["fields"])
                elif generic and generic.group(1) == "Map":
                    what = "key and value pairs"
                else:
                    what = "one value per row"
                children.append((child, (doc + " " if doc else "") + "(" + what + ")"))
                continue
            if ann(f, "ManyToOne") or ann(f, "OneToOne"):
                one = ann(f, "OneToOne")
                if one and attr(one, "mappedBy"):
                    continue
                jc = ann(f, "JoinColumn")
                col = attr(jc, "name") if jc and attr(jc, "name") else snake(fname) + "_id"
                target = table_name(entities[base]) if base in entities else base
                cols.append((col, "uuid", ("Link to `%s`. " % target) + doc))
                rels.append((target, tname, "one-to-one" if one else "one-to-many", col))
                continue
            if ann(f, "Embedded") or (base in classes and not is_entity(classes[base]) and base != "BaseEntity"):
                for ef in classes.get(base, {"fields": []})["fields"]:
                    t, extra = describe_type(ef["type"].split(".")[-1], enums, ef)
                    cols.append((snake(ef["name"]), t, ("Part of %s. " % fname) + extra))
                continue
            col_a = ann(f, "Column")
            cname = attr(col_a, "name") if col_a and attr(col_a, "name") else snake(fname)
            sql, extra = describe_type(base, enums, f)
            flags = []
            if ann(f, "Id"):
                flags.append("Primary key")
            if col_a and attr(col_a, "unique") == "true":
                flags.append("Unique")
            if col_a and attr(col_a, "nullable") == "false":
                flags.append("Required")
            note = ". ".join(x for x in [", ".join(flags), extra, doc] if x)
            cols.append((cname, sql, note))
        ta = next((x for x in info["annotations"] if x.startswith("@Table")), "")
        for uc in re.findall(r"@UniqueConstraint\(([^)]*)\)", ta):
            cn = re.findall(r"\"([^\"]+)\"", uc.split("columnNames")[-1]) if "columnNames" in uc else []
            if cn:
                notes.append("Unique together: " + ", ".join("`%s`" % c for c in cn))
        for ix in re.findall(r"@Index\(([^)]*)\)", ta):
            cl = attr("x(" + ix + ")", "columnList")
            if cl:
                notes.append("Index on " + ", ".join("`%s`" % c.strip() for c in cl.split(",")))
        tables[name] = {"table": tname, "doc": first_sentence(info["doc"]) if info["doc"] else "", "cols": cols,
                        "children": children, "notes": notes, "file": info["file"]}
    for name, extra in owned.items():
        have = {c[0] for c in tables[name]["cols"]}
        tables[name]["cols"] += [c for c in extra if c[0] not in have]
    return tables, rels


def mermaid(names, tables, rels):
    wanted = {tables[n]["table"] for n in names if n in tables}
    lines = ["```mermaid", "erDiagram"]
    seen = set()
    for parent, child, kind, col in rels:
        if child in wanted or parent in wanted:
            key = (parent, child, col)
            if key in seen:
                continue
            seen.add(key)
            arrow = "||--o|" if kind == "one-to-one" else "||--o{"
            lines.append("    %s %s %s : %s" % (parent.upper(), arrow, child.upper(), col))
    for t in sorted(wanted):
        if not any(t.upper() in l for l in lines[2:]):
            lines.append("    %s" % t.upper())
    lines.append("```")
    return "\n".join(lines)


def main():
    classes, enums = load()
    tables, rels = build(classes, enums)
    grouped = {n for _, _, names in DOMAINS for n in names}
    missing = sorted(set(tables) - grouped)
    if missing:
        sys.exit("Entities not assigned to a domain in DOMAINS: " + ", ".join(missing))
    out = []
    out.append("# Store database design\n")
    out.append("> Generated by `scripts/docs/store_db.py` from the entity classes in\n"
               "> `projects/store-api/src/main/java/com/jewelry/backend/entity`. Do not edit by hand; change the\n"
               "> entity, then run the script again.\n")
    out.append("The store API keeps its data in one PostgreSQL database. There are no migration files: Hibernate\n"
               "creates and extends the tables from the entity classes when the API starts (`ddl-auto=update`). It adds\n"
               "tables and columns but never drops or retypes one, so a type change needs a patch in\n"
               "[`config/SchemaPatches.java`](../../projects/store-api/src/main/java/com/jewelry/backend/config/SchemaPatches.java).\n")
    out.append("Conventions that hold for every table unless a table says otherwise:\n")
    out.append("- The primary key is `id`, a UUID. `created_at` and `updated_at` are filled in automatically.\n"
               "- Column names are the Java field names in snake_case. A link to another table is `<name>_id`.\n"
               "- Money is `numeric` in rupees. Status columns are text; the allowed values are listed where the code\n"
               "  defines them as an enum, otherwise in the comment beside the field.\n"
               "- Lists and maps on an entity (photos, specifications) live in a child table named\n"
               "  `<table>_<field>` with a link back to the parent row.\n")
    out.append("%d tables are described here, in %d groups.\n" % (len(tables), len(DOMAINS)))
    out.append("| Group | Tables |\n|---|---|")
    for title, _, names in DOMAINS:
        anchor = re.sub(r"[^a-z0-9 -]", "", title.lower()).replace(" ", "-")
        out.append("| [%s](#%s) | %s |" % (title, anchor, ", ".join("`%s`" % tables[n]["table"] for n in names if n in tables)))
    out.append("")
    for title, blurb, names in DOMAINS:
        out.append("## %s\n\n%s\n" % (title, blurb))
        out.append(mermaid(names, tables, rels) + "\n")
        for n in names:
            if n not in tables:
                continue
            t = tables[n]
            out.append("### `%s`\n" % t["table"])
            src = "[`%s`](../../projects/store-api/src/main/java/com/jewelry/backend/entity/%s)" % (t["file"], t["file"])
            out.append((t["doc"] + " " if t["doc"] else "") + "Entity: " + src + ".\n")
            out.append("| Column | Type | Notes |\n|---|---|---|")
            for c, ty, note in t["cols"]:
                out.append("| `%s` | %s | %s |" % (c, ty, note.replace("|", "\\|").strip()))
            out.append("")
            if t["children"]:
                out.append("Child tables:\n")
                for child, what in t["children"]:
                    out.append("- `%s`: %s" % (child, what.strip()))
                out.append("")
            for note in t["notes"]:
                out.append("- " + note)
            if t["notes"]:
                out.append("")
    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text("\n".join(out).rstrip() + "\n", encoding="utf-8", newline="\n")
    print("wrote %s: %d tables, %d relationships" % (OUT.relative_to(ROOT), len(tables), len(rels)))


if __name__ == "__main__":
    main()
