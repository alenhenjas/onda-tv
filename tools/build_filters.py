"""Builds ONDA's content-blocking assets from public filter lists.

Downloads (or reuses from tools/.cache) EasyList, EasyList Italy, the EasyList popup
lists, HaGeZi Pro and StevenBlack hosts, then writes:
  app/src/main/assets/adhosts.txt                  domain blocklist (subdomains of listed parents removed)
  app/src/main/assets/filters/net_rules.txt        URL/path rules (ABP syntax subset)
  app/src/main/assets/filters/cosmetic_*.txt|css   element-hiding rules

usage: python3 tools/build_filters.py [cache_dir]
"""
import sys, os, re, urllib.request

LISTS = {
    'easylist_general_hide.txt': 'https://raw.githubusercontent.com/easylist/easylist/master/easylist/easylist_general_hide.txt',
    'easylist_specific_hide.txt': 'https://raw.githubusercontent.com/easylist/easylist/master/easylist/easylist_specific_hide.txt',
    'easylist_general_block.txt': 'https://raw.githubusercontent.com/easylist/easylist/master/easylist/easylist_general_block.txt',
    'easylist_adservers_popup.txt': 'https://raw.githubusercontent.com/easylist/easylist/master/easylist/easylist_adservers_popup.txt',
    'easylist_thirdparty_popup.txt': 'https://raw.githubusercontent.com/easylist/easylist/master/easylist/easylist_thirdparty_popup.txt',
    'easylistitaly.txt': 'https://easylist-downloads.adblockplus.org/easylistitaly.txt',
    'hagezi.txt': 'https://raw.githubusercontent.com/hagezi/dns-blocklists/main/wildcard/pro-onlydomains.txt',
    'sb.txt': 'https://raw.githubusercontent.com/StevenBlack/hosts/master/hosts',
}
src = sys.argv[1] if len(sys.argv) > 1 else os.path.join(os.path.dirname(os.path.abspath(__file__)), '.cache')
os.makedirs(src, exist_ok=True)
for name, url in LISTS.items():
    dst = os.path.join(src, name)
    if not os.path.exists(dst):
        print('download', url)
        urllib.request.urlretrieve(url, dst)
out = os.path.join(os.path.dirname(__file__), '..', 'app', 'src', 'main', 'assets', 'filters')
os.makedirs(out, exist_ok=True)

def lines(name):
    with open(os.path.join(src, name), encoding='utf-8', errors='ignore') as f:
        for l in f:
            l = l.strip()
            if l and not l.startswith('!') and not l.startswith('['):
                yield l

EXT = re.compile(r':-abp-|:has-text|:matches-|:xpath|:style\(|:remove|:upward|:watch-attr|:min-text|:others|:matches-css')
generic, specific, exceptions, net = [], [], [], []
domains = set()
for name in ['easylist_general_hide.txt', 'easylist_specific_hide.txt', 'easylist_general_block.txt', 'easylistitaly.txt', 'easylist_adservers_popup.txt', 'easylist_thirdparty_popup.txt']:
    for l in lines(name):
        if '#?#' in l or '#$#' in l or '#%#' in l or '##+js' in l:
            continue
        if '#@#' in l:
            d, sel = l.split('#@#', 1)
            for dom in d.split(','):
                if dom and not dom.startswith('~'):
                    exceptions.append(dom + '\t' + sel)
            continue
        if '##' in l:
            d, sel = l.split('##', 1)
            if EXT.search(sel) or sel.startswith('^'):
                continue
            if not d:
                generic.append(sel)
            else:
                for dom in d.split(','):
                    if dom and not dom.startswith('~'):
                        specific.append(dom + '\t' + sel)
            continue
        # regole di rete
        m = re.fullmatch(r'\|\|([a-z0-9.-]+)\^(\$third-party|\$popup|\$popup,third-party|\$third-party,popup)?', l)
        if m:
            domains.add(m.group(1)); continue
        net.append(l)

# css generico: una regola per selettore, così un selettore non supportato non annulla gli altri
# solo selettori semplici #id e .classe: il browser li indicizza e non rallentano le pagine pesanti
# (quelli con attributi o combinatori vengono ricalcolati a ogni modifica della pagina, es. nei player video)
SIMPLE = re.compile(r'^(?:[a-z0-9]+)?(?:#[A-Za-z_][\w-]*|\.[A-Za-z_][\w-]*)$')
with open(os.path.join(out, 'cosmetic_generic.css'), 'w') as f:
    seen = set()
    for s in generic:
        if s in seen or not SIMPLE.match(s): continue
        seen.add(s)
        f.write(s + '{display:none!important}\n')
    print('generici veloci tenuti', len(seen))
with open(os.path.join(out, 'cosmetic_specific.txt'), 'w') as f:
    f.write('\n'.join(sorted(set(specific))))
with open(os.path.join(out, 'cosmetic_exceptions.txt'), 'w') as f:
    f.write('\n'.join(sorted(set(exceptions))))

OK_OPTS = {'third-party', '~third-party', 'script', '~script', 'image', '~image', 'stylesheet', '~stylesheet',
           'subdocument', '~subdocument', 'xmlhttprequest', '~xmlhttprequest', 'media', '~media', 'object', '~object',
           'other', '~other', 'popup', 'websocket', 'ping', 'font', '~font', 'match-case'}
rules = []
for l in net:
    allow = l.startswith('@@')
    body = l[2:] if allow else l
    pat, _, opts = body.partition('$')
    ol = [o for o in opts.split(',') if o] if opts else []
    if any(o not in OK_OPTS for o in ol):
        continue  # opzioni non gestite (domain=, csp, redirect, ...): scartata
    if not pat or len(pat) < 4 or pat.startswith('/') and pat.endswith('/') and len(pat) > 2 and any(c in pat for c in '()[]\\'):
        continue  # regex abp: scartate
    party = 'T' if 'third-party' in ol else ('F' if '~third-party' in ol else '-')
    rules.append(('A' if allow else 'B') + party + '\t' + pat.lower())
with open(os.path.join(out, 'net_rules.txt'), 'w') as f:
    f.write('\n'.join(rules))

# domini: hagezi + stevenblack + regole ||dominio^ delle liste
for l in open(os.path.join(src, 'hagezi.txt')):
    l = l.strip()
    if l and not l.startswith('#'): domains.add(l.lower())
for l in open(os.path.join(src, 'sb.txt')):
    l = l.strip()
    if l.startswith('0.0.0.0 '):
        d = l.split()[1].lower()
        if d != '0.0.0.0': domains.add(d)
compact = []
for d in domains:
    p = d.split('.')
    if not any('.'.join(p[i:]) in domains for i in range(1, len(p) - 1)):
        compact.append(d)
with open(os.path.join(out, '..', 'adhosts.txt'), 'w') as f:
    f.write('\n'.join(sorted(compact)))
print('generici', len(set(generic)), 'specifici', len(set(specific)), 'eccezioni', len(set(exceptions)),
      'regole rete', len(rules), 'domini', len(compact))
