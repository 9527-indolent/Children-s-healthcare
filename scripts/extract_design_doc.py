import glob
from docx import Document
from docx.oxml.ns import qn

path = glob.glob('deliverables/前期成果/*详细设计说明书.docx')[0]
doc = Document(path)
out = []
out.append('FILE: ' + path)
out.append('\n===== PARAGRAPHS =====')
for i, p in enumerate(doc.paragraphs):
    text = p.text.strip()
    if text:
        style = p.style.name if p.style is not None else ''
        out.append(f'[P{i}][{style}] {text}')
out.append('\n===== TABLES =====')
for ti, table in enumerate(doc.tables):
    out.append(f'\n--- TABLE {ti} rows={len(table.rows)} cols={len(table.columns)} ---')
    for row in table.rows:
        cells = [c.text.strip().replace('\n', ' / ') for c in row.cells]
        out.append(' | '.join(cells))

with open('deliverables/详细设计说明书_提取.txt', 'w', encoding='utf-8') as f:
    f.write('\n'.join(out))
print('written', 'deliverables/详细设计说明书_提取.txt', 'paragraphs', len(doc.paragraphs), 'tables', len(doc.tables))
