"""Phone UI contract test: render the shipped HTML in Chromium; real buttons, simulated TV+NAS.
Usage: python tools/phone_remote_smoke.py <phone_remote.html> [headless-shell executable]
No NAS, external endpoints, credentials, or Android hardware used. Requires playwright for Python.
"""
import json,re,sys
from pathlib import Path
from playwright.sync_api import sync_playwright
src=Path(sys.argv[1]).read_text()
base='/qr-token-test'
html=src.replace('{{base}}',json.dumps(base)).replace('{{nonce}}','scripttest')
state={'partyMode':False,'theme':'gold','page':'plugins','title':'Demo','queueSize':0,'qualities':[],'mode':'sequential','online':True,'sources':[],'tasks':{}}
metadata={'title':'<b>日本語 专辑</b>','artist':'测试','album':'一'}
calls=[]; errs=[]
def route(r):
 u=r.request.url
 if '/action' in u:
  body=r.request.post_data_json
  if body['type']=='aura':
   val=json.loads(body['value']);calls.append(val)
   if val['op']=='audio':
    data={'ok':True,'mode':'PURE','volume':75,'text':'模拟信号链：设备未知'}
   elif val['op'] in ('browse','open','page'):
    data={'ok':True,'kind':val.get('kind','ALBUM_TRACKS'),'groups':[],'songs':[metadata],'ref':'snapshot-1','page':1,'more':True}
   else:data={'ok':True}
  else:data={'ok':True}
  r.fulfill(status=200,json=data)
 elif '/state' in u:r.fulfill(status=200,json=state)
 elif u.split('#')[0].endswith(base):
  r.fulfill(status=200,content_type='text/html',headers={'Content-Security-Policy':"default-src 'none'; style-src 'unsafe-inline'; script-src 'nonce-scripttest'; connect-src 'self'; img-src 'self' data:; form-action 'self'; base-uri 'none'; frame-ancestors 'none'"},body=html)
 else:r.abort()
def checked(s): print('PASS: '+s,flush=True)
with sync_playwright() as pw:
 b=pw.chromium.launch(executable_path=sys.argv[2] if len(sys.argv)>2 else None,args=['--no-sandbox','--disable-dev-shm-usage'])
 page=b.new_page();page.route('**/*',route);page.on('pageerror',lambda err: errs.append(str(err)))
 page.on('dialog',lambda d:d.accept())
 page.goto('http://127.0.0.1:39211'+base+'#settings')
 page.locator('#tab-settings').click()
 page.locator('#aura-card summary').click()
 page.locator("#aura-diag").filter(has_text="75%").wait_for()
 checked('Signal path and volume render from authenticated-session JSON')
 page.locator('#aura-kind').select_option('ALBUMS');page.locator('#aura-browse').click()
 page.locator('#aura-results button').first.wait_for()
 assert not page.locator('#aura-results b').count() and '<b>' in page.locator('#aura-results').inner_text()
 checked('Fn private metadata treated as literal text')
 page.locator('#aura-results').get_by_text('加入队列',exact=True).click()
 page.wait_for_timeout(80);assert any(x=={'op':'queue','ref':'snapshot-1','index':0} for x in calls)
 checked('Queue command uses TV-issued opaque page handle, no stream URL')
 page.locator('#aura-eq').fill('Preamp: -4 dB');page.locator('#aura-eq-save').click()
 page.wait_for_timeout(100);assert any(x=={'op':'configure','mode':'DSP','eq':'Preamp: -4 dB'} for x in calls)
 checked('From Pure, confirmation switches to PCM DSP before EQ')
 page.locator('#aura-geq-size').select_option('31');assert page.locator('#aura-geq input').count()==31
 page.locator('#aura-geq input').first.fill('2');page.locator('#aura-geq-save').click();page.wait_for_timeout(100)
 geq=next(json.loads(x['eq']) for x in calls if x['op']=='configure' and x.get('eq','').startswith('{'))
 assert len(geq['bands'])==31 and geq['bands'][0]['gainDb']==2
 checked('31 measured-band settings serialize a replacement filter bank')
 page.locator('#aura-term').fill('ひかり');page.locator('#aura-search button').click();page.wait_for_timeout(100)
 assert any(x.get('query')=='ひかり' for x in calls)
 checked('Japanese search reaches Fn endpoint action')
 page.locator('#aura-mode').select_option('SURROUND');page.locator('#aura-mode-save').click();page.wait_for_timeout(100)
 assert any(x=={'op':'configure','mode':'SURROUND'} for x in calls)
 checked('Surround selection does not carry stale DSP parameters')
 state['partyMode']=True;page.locator("#aura-card").wait_for(state="hidden",timeout=15000);assert not page.locator('#aura-results').inner_text()
 checked('Guest mode hides private browser and clears displayed metadata')
 assert not errs,errs
 checked('No JavaScript runtime errors in smoke sequence');b.close()
