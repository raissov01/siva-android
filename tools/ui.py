#!/usr/bin/env python3
"""Drive the app on the emulator (ALWAYS emulator-5554). ui.py tap <text|id:tag|desc:x>  |  ui.py shot <name>  |  ui.py dump
   ui.py type <text>  |  ui.py key <BACK|ENTER>  |  ui.py swipe up|down"""
import re, subprocess, sys, time, xml.etree.ElementTree as ET
ADB = ['adb', '-s', 'emulator-5554']
def sh(*a): return subprocess.run(ADB + list(a), capture_output=True, text=True).stdout
def dump():
    for _ in range(3):
        sh('shell', 'uiautomator', 'dump', '/sdcard/ui.xml')
        raw = subprocess.run(ADB + ['exec-out', 'cat', '/sdcard/ui.xml'], capture_output=True).stdout.decode('utf-8', 'replace')
        try: return ET.fromstring(raw)
        except ET.ParseError: time.sleep(1)
    return ET.fromstring('<hierarchy/>')
def find(q):
    root = dump()
    for n in root.iter('node'):
        rid, txt, desc = n.get('resource-id', ''), n.get('text', ''), n.get('content-desc', '')
        if (q.startswith('id:') and rid.endswith(q[3:])) or (q.startswith('desc:') and q[5:] in desc) or (not q.startswith(('id:', 'desc:')) and q in txt):
            x1, y1, x2, y2 = map(int, re.findall(r'\d+', n.get('bounds')))
            return (x1 + x2) // 2, (y1 + y2) // 2
    return None
cmd = sys.argv[1]
if cmd == 'tap':
    for _ in range(3):
        p = find(sys.argv[2])
        if p: sh('shell', 'input', 'tap', str(p[0]), str(p[1])); time.sleep(float(sys.argv[3]) if len(sys.argv) > 3 else 1.2); print('tapped', sys.argv[2], p); break
        time.sleep(1)
    else: print('NOT FOUND', sys.argv[2]); sys.exit(1)
elif cmd == 'shot':
    out = f'docs/screens/{sys.argv[2]}.png'
    open(out, 'wb').write(subprocess.run(ADB + ['exec-out', 'screencap', '-p'], capture_output=True).stdout); print(out)
elif cmd == 'type': sh('shell', 'input', 'text', sys.argv[2].replace(' ', '%s')); time.sleep(0.5)
elif cmd == 'key': sh('shell', 'input', 'keyevent', 'KEYCODE_' + sys.argv[2]); time.sleep(0.8)
elif cmd == 'swipe':
    if sys.argv[2] == 'up': sh('shell', 'input', 'swipe', '540', '1800', '540', '700', '300')
    else: sh('shell', 'input', 'swipe', '540', '700', '540', '1800', '300')
    time.sleep(1)
elif cmd == 'dump':
    for n in dump().iter('node'):
        t = n.get('text') or n.get('content-desc') or ''
        rid = n.get('resource-id', '')
        if t or rid: print(rid, '|', t[:60], '|', n.get('bounds'))
