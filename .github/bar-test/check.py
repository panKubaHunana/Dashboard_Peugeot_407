import re
import subprocess
import time
import xml.etree.ElementTree as ET

def shell(*args):
    return subprocess.check_output(['adb', 'shell', *args], text=True)

def dashboard():
    shell('am','start','-n','cz.kuba.dash407/.MainActivity','--es','cz.kuba.dash407.GO','home')
    time.sleep(2)

def find(label):
    for _ in range(10):
        shell('uiautomator','dump','/sdcard/window.xml')
        nodes=list(ET.fromstring(shell('cat','/sdcard/window.xml')).iter('node'))
        hit=next((n for n in nodes if label in (n.get('content-desc'),n.get('text'))),None)
        if hit is not None:
            return hit
        time.sleep(1)
    raise AssertionError((label,[(n.get('text'),n.get('content-desc')) for n in nodes]))

def tap(label):
    box=find(label).get('bounds')
    x,y,r,b=map(int,re.findall(r'\d+',box))
    shell('input','tap',str((x+r)//2),str((y+b)//2))
    time.sleep(1)

def volume():
    return int(re.search(r'volume is (\d+)',shell('media','volume','--stream','3','--get')).group(1))

dashboard()
for name,pkg in [('YouTube Music','com.google.android.apps.youtube.music'),('Mapy.com','cz.seznam.mapy'),('Pitomeček','com.openai.chatgpt')]:
    tap(name)
    stacks=shell('am','stack','list')
    print(stacks, flush=True)
    assert any(pkg in stack and 'mode=freeform' in stack.lower() for stack in re.split(r'(?=Stack id=)',stacks)), (name,stacks)
    shell('am','force-stop',pkg)
    dashboard()
shell('media','volume','--stream','3','--set','5')
tap('Zvýšit hlasitost')
assert volume()==6
tap('Snížit hlasitost')
assert volume()==5
tap('Diagnostika')
find('Kniha jízd')
tap('Kniha jízd – Statistika')
find('Tento měsíc')
print('Ověřeno všech sedm tlačítek včetně režimu oken a hlasitosti médií.')
