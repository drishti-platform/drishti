import page_compare as C
_orig = C.diff
def dbg(j, s):
    g = _orig(j, s)
    if g:
        print('PAGE', j['title'][:40], '|', len(g))
        print('  JH', [(l, t[:30]) for l, t in j['a11y']['headings']][:14]); print('  SH', [(l, t[:30]) for l, t in s['a11y']['headings']][:14])
        print('  JL', j['a11y']['landmarks'][:10]); print('  SL', s['a11y']['landmarks'][:10])
    return g
C.diff = dbg
from test_page_shadow_families_browser import *
