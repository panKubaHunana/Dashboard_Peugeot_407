import re
import subprocess
import time
import xml.etree.ElementTree as ET

def shell(*args):
    return subprocess.check_output(['adb', 'shell', *args], text=True)

def find(labels):
    for _ in range(25):
        shell('uiautomator', 'dump', '/sdcard/update-test.xml')
        nodes = ET.fromstring(shell('cat', '/sdcard/update-test.xml')).iter('node')
        texts = []
        for node in nodes:
            texts.append(node.get('text',''))
            if texts[-1].lower() in labels:
                return node
        time.sleep(1)
    raise AssertionError((labels,texts))

def tap(labels):
    node=find(labels)
    x,y,r,b=map(int,re.findall(r'\d+',node.get('bounds')))
    shell('input','tap',str((x+r)//2),str((y+b)//2))

subprocess.run(['adb','install','-g','Dash407-4.7.1.46.apk'],check=True)
shell('settings','put','secure','immersive_mode_confirmations','confirmed')
shell('appops','set','cz.kuba.dash407','REQUEST_INSTALL_PACKAGES','allow')
shell('am','start','-n','cz.kuba.dash407/.MainActivity')
find({'nová verze 5.0'})
print('Stará aplikace nabídla verzi 5.0.',flush=True)
tap({'stáhnout a nainstalovat'})
tap({'install','instalovat','update','aktualizovat'})
for _ in range(60):
    if 'versionName=5.0\n' in shell('dumpsys','package','cz.kuba.dash407'):
        print('Stažení a instalace přes starou verzi ověřeny.',flush=True)
        break
    time.sleep(1)
else:
    raise AssertionError('Verze po instalaci není 5.0.')
