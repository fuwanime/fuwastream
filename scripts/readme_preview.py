#!/usr/bin/env python3
"""Render README.md offline the way GitHub would, for a visual check."""
import base64
import mimetypes
import os
import re
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))


def b64(path):
    full = os.path.join(ROOT, path)
    if not os.path.exists(full):
        return None
    if os.environ.get("README_PREVIEW_RELPATH"):
        return path
    mime = mimetypes.guess_type(full)[0] or "image/png"
    with open(full, "rb") as fh:
        return f"data:{mime};base64," + base64.b64encode(fh.read()).decode()


def inline(text):
    # images first (they can contain [] etc.)
    def img(m):
        alt, src = m.group(1), m.group(2)
        if src.startswith("docs/"):
            data = b64(src)
            src = data or src
        return f'<img alt="{alt}" src="{src}">'

    text = re.sub(r'!\[([^\]]*)\]\(([^)]+)\)', img, text)
    text = re.sub(r'\[([^\]]+)\]\(([^)]+)\)',
                  lambda m: f'<a href="{m.group(2)}">{m.group(1)}</a>', text)
    text = re.sub(r'\*\*([^*]+)\*\*', r'<strong>\1</strong>', text)
    text = re.sub(r'(?<!\*)\*([^*]+)\*(?!\*)', r'<em>\1</em>', text)
    text = re.sub(r'`([^`]+)`', r'<code>\1</code>', text)
    return text


def raw_html(line):
    """Inline local images referenced by a raw HTML line, so the preview is self-contained."""
    def repl(m):
        quote, src = m.group(1), m.group(2)
        if src.startswith("docs/"):
            data = b64(src)
            if data:
                return f'src={quote}{data}{quote}'
        return m.group(0)

    return re.sub(r'src=(["\'])(docs/[^"\']+)\1', repl, line)



def render(md):
    out, in_code, code_lang, table_buf, in_details, details_open = [], False, "", [], 0, ""
    lines = md.split("\n")
    i = 0

    def flush_table():
        nonlocal table_buf
        if not table_buf:
            return []
        rows = [r for r in table_buf if not re.fullmatch(r'\s*\|?[\s:|-]+\|?\s*', r)]
        html = ['<table>']
        for idx, row in enumerate(rows):
            cells = [c.strip() for c in row.strip().strip("|").split("|")]
            tag = "th" if idx == 0 else "td"
            html.append("<tr>" + "".join(f"<{tag}>{inline(c)}</{tag}>" for c in cells) + "</tr>")
        html.append("</table>")
        table_buf = []
        return html

    while i < len(lines):
        line = lines[i]
        if line.strip().startswith("```"):
            if not in_code:
                in_code, code_lang = True, line.strip()[3:]
                out.append("<pre><code>")
            else:
                in_code = False
                out.append("</code></pre>")
            i += 1
            continue
        if in_code:
            out.append(line.replace("<", "&lt;").replace(">", "&gt;"))
            i += 1
            continue
        if line.strip().startswith("|"):
            table_buf.append(line)
            i += 1
            continue
        out.extend(flush_table())

        if "<details>" in line:
            in_details += 1
            out.append("<details>")
            i += 1
            continue
        if "</details>" in line:
            in_details = max(0, in_details - 1)
            out.append("</details>")
            i += 1
            continue
        if line.strip().startswith("<summary>"):
            out.append(line.strip())
            i += 1
            continue
        m = re.match(r'^(#{1,6}) (.+)$', line)
        if m:
            lvl = len(m.group(1))
            txt = m.group(2)
            anchor = re.sub(r'[^\w\s-]', '', txt.lower().replace("&amp;", "")).strip()
            anchor = re.sub(r'\s+', '-', anchor)
            out.append(f'<h{lvl} id="{anchor}">{inline(txt)}</h{lvl}>')
            i += 1
            continue
        if line.startswith(">"):
            buf = []
            while i < len(lines) and (lines[i].startswith(">") or lines[i].strip() == ""):
                if lines[i].startswith(">"):
                    buf.append(lines[i].lstrip("> ").rstrip())
                elif i + 1 < len(lines) and not lines[i + 1].startswith(">"):
                    break
                i += 1
            kind = "note"
            if buf and buf[0].upper().startswith("[!TIP]"):
                kind = "tip"
                buf[0] = buf[0][6:].strip()
            elif buf and buf[0].upper().startswith("[!IMPORTANT]"):
                kind = "important"
                buf[0] = buf[0][12:].strip()
            out.append(f'<blockquote class="{kind}">' + inline("<br>".join(b for b in buf if b)) + "</blockquote>")
            continue
        if re.match(r'^\s*[-*] ', line):
            out.append("<ul>")
            while i < len(lines) and re.match(r'^\s*[-*] ', lines[i]):
                out.append("<li>" + inline(re.sub(r'^\s*[-*] ', '', lines[i])) + "</li>")
                i += 1
            out.append("</ul>")
            continue
        if re.match(r'^\s*\d+\. ', line):
            out.append("<ol>")
            while i < len(lines) and re.match(r'^\s*\d+\. ', lines[i]):
                out.append("<li>" + inline(re.sub(r'^\s*\d+\. ', '', lines[i])) + "</li>")
                i += 1
            out.append("</ol>")
            continue
        if line.strip() == "---":
            out.append("<hr>")
            i += 1
            continue
        if line.strip() == "":
            out.append("")
            i += 1
            continue
        if line.strip().startswith("<") and not line.strip().startswith("<img"):
            out.append(raw_html(line))
            i += 1
            continue
        out.append("<p>" + inline(raw_html(line)) + "</p>")
        i += 1
    out.extend(flush_table())
    return "\n".join(out)


def main():
    src = sys.argv[1] if len(sys.argv) > 1 else os.path.join(ROOT, "README.md")
    dst = sys.argv[2] if len(sys.argv) > 2 else "/tmp/readme-preview.html"
    md = open(src, encoding="utf-8").read()
    body = render(md)
    html = f"""<!doctype html><html><head><meta charset="utf-8">
<style>
body{{background:#0d1117;color:#e6edf3;font:16px/1.6 -apple-system,BlinkMacSystemFont,'Segoe UI',Helvetica,Arial,sans-serif;
max-width:900px;margin:0 auto;padding:32px}}
a{{color:#4493f8;text-decoration:none}} a:hover{{text-decoration:underline}}
h1,h2{{border-bottom:1px solid #30363d;padding-bottom:.3em;margin-top:32px}}
img{{max-width:100%}}
table{{border-collapse:collapse;width:100%;margin:16px 0;display:block;overflow:auto}}
td,th{{border:1px solid #30363d;padding:6px 13px;vertical-align:top}}
tr:nth-child(2n){{background:#161b22}}
code{{background:#262c36;padding:.2em .4em;border-radius:6px;font-size:85%}}
pre{{background:#161b22;padding:16px;border-radius:6px;overflow:auto}}
pre code{{background:none;padding:0}}
blockquote{{margin:0;padding:0 1em;color:#9198a1;border-left:.25em solid #3d444d}}
blockquote.tip{{border-left-color:#3fb950;background:#12261e}}
blockquote.important{{border-left-color:#d29922;background:#2b2111}}
sub{{color:#9198a1}}
details{{margin:8px 0}} summary{{cursor:pointer;font-weight:600}}
ul,ol{{padding-left:2em}}
hr{{border:0;border-top:1px solid #30363d;margin:24px 0}}
div[align=center]{{text-align:center}}
</style></head><body>{body}</body></html>"""
    open(dst, "w", encoding="utf-8").write(html)
    print(f"wrote {dst} ({len(html)//1024} KB)")


if __name__ == "__main__":
    main()
