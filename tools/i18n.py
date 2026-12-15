#!/usr/bin/env python3
"""Language files of both apps: common/src/main/assets/i18n/<code>.properties (docs/TRANSLATING.md).

    python3 tools/i18n.py status                         how complete each language is, and what's wrong
    python3 tools/i18n.py new it Italiano it-IT          start it.properties (texts to translate marked TRANSLATE)
    python3 tools/i18n.py update it                      add the texts English gained since, in English's order

Untranslated texts are written as comment lines:

    # TRANSLATE: navHome = Home

Translate the text after "=" and delete "# TRANSLATE: ". Until then the app shows that text in English.
"""
import os
import re
import sys

DIR = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'common', 'src', 'main', 'assets', 'i18n')
MARK = '# TRANSLATE: '
PLACEHOLDER = re.compile(r'\{(\w+)\}')
META = ('language.name', 'language.locale')
OPTIONAL = ('language.recipes',)  # recipe language when it is not the UI language (docs/TRANSLATING.md)


def unescape(v):
    out = []; i = 0
    while i < len(v):
        c = v[i]
        if c == '\\' and i + 1 < len(v):
            n = v[i + 1]
            if n == 'u': out.append(chr(int(v[i + 2:i + 6], 16))); i += 6; continue
            out.append({'n': '\n', 't': '\t', 'r': '\r', 'f': '\f'}.get(n, n)); i += 2; continue
        out.append(c); i += 1
    return ''.join(out)


def escape(v):
    v = v.replace('\\', '\\\\').replace('\n', '\\n').replace('\t', '\\t')
    return '\\' + v if v.startswith(' ') else v


def entry(line):
    """'key = value' -> (key, value), else None."""
    m = re.match(r'\s*([^\s=:#!][^=:]*?)\s*[=:]\s?(.*)$', line)
    if not m: return None
    return m.group(1), unescape(m.group(2).lstrip())


def read(code):
    """(texts, pending): translated keys, and keys marked TRANSLATE."""
    texts, pending = {}, {}
    with open(os.path.join(DIR, code + '.properties'), encoding='utf-8') as f:
        for line in f.read().split('\n'):
            if line.startswith(MARK):
                e = entry(line[len(MARK):])
                if e: pending[e[0]] = e[1]
            elif not line.lstrip().startswith(('#', '!')):
                e = entry(line)
                if e: texts[e[0]] = e[1]
    return texts, pending


def codes():
    return sorted(f[:-len('.properties')] for f in os.listdir(DIR) if f.endswith('.properties'))


def write(code, own, meta):
    """Rewrites <code>.properties in en.properties' layout: own texts where there are, TRANSLATE lines elsewhere."""
    with open(os.path.join(DIR, 'en.properties'), encoding='utf-8') as f:
        en_lines = f.read().split('\n')
    out = []
    for line in en_lines:
        e = None if line.lstrip().startswith('#') else entry(line)
        if e is None:
            out.append(line.replace('app texts: English.', 'app texts: %s.' % meta['language.name']))
        elif e[0] in META:
            out.append('%s = %s' % (e[0], escape(meta[e[0]])))
            if e[0] == 'language.locale':  # an optional recipe language stays right after the locale
                out.extend('%s = %s' % (k, escape(meta[k])) for k in OPTIONAL if meta.get(k))
        elif e[0] in own:
            out.append('%s = %s' % (e[0], escape(own[e[0]])))
        else:
            out.append('%s%s = %s' % (MARK, e[0], escape(e[1])))
    with open(os.path.join(DIR, code + '.properties'), 'w', encoding='utf-8') as f:
        f.write('\n'.join(out))


def status():
    en, _ = read('en')
    keys = [k for k in en if k not in META]
    bad = False
    for code in codes():
        texts, _ = read(code)
        done = [k for k in keys if k in texts]
        same = [k for k in done if code != 'en' and texts[k] == en[k] and re.search('[A-Za-z]{4}', en[k])]
        print('%-3s %-12s %4d/%d translated%s' % (code, texts.get('language.name', '?'), len(done), len(keys),
                                                  ', %d still identical to English' % len(same) if same else ''))
        for k in sorted(set(texts) - set(en) - set(OPTIONAL)):
            print('    unknown key (not in en.properties): %s' % k); bad = True
        for k in done:
            if set(PLACEHOLDER.findall(texts[k])) != set(PLACEHOLDER.findall(en[k])):
                print('    %s: placeholders %s, English has %s' % (k, sorted(set(PLACEHOLDER.findall(texts[k]))),
                                                                   sorted(set(PLACEHOLDER.findall(en[k]))))); bad = True
        for k in META:
            if not texts.get(k): print('    %s is missing' % k); bad = True
    return 1 if bad else 0


def main(argv):
    if len(argv) >= 2 and argv[1] == 'status':
        return status()
    if len(argv) in (5, 6) and argv[1] == 'new':
        code, name, locale = argv[2:5]
        recipes = argv[5] if len(argv) == 6 else ''  # optional: recipes in another language than the UI's
        if not re.fullmatch(r'[a-z]{2,3}', code): sys.exit('the code is the ISO 639 language code: it, de, fr, es, nl...')
        if os.path.exists(os.path.join(DIR, code + '.properties')): sys.exit('%s.properties exists: use update' % code)
        write(code, {}, {'language.name': name, 'language.locale': locale, 'language.recipes': recipes})
        print('wrote common/src/main/assets/i18n/%s.properties' % code)
        return 0
    if len(argv) == 3 and argv[1] == 'update':
        texts, _ = read(argv[2])
        write(argv[2], texts, {k: texts.get(k, '') for k in META + OPTIONAL})
        return status()
    print(__doc__)
    return 2


if __name__ == '__main__':
    sys.exit(main(sys.argv))
