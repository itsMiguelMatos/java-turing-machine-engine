"""Optional browser integration test: pip install playwright; python -m playwright install chromium.
Build target/engine.jar first. Set CHROMIUM_PATH when using a system Chromium.
"""
import os
import subprocess
from pathlib import Path
from playwright.sync_api import sync_playwright

os.chdir(Path(__file__).resolve().parent.parent)
server = subprocess.Popen(["java", "-Djava.awt.headless=true", "-jar", "target/engine.jar", "lab"],
                          stdout=subprocess.PIPE, text=True)
try:
    first = server.stdout.readline()
    if "http://127.0.0.1:" not in first:
        raise RuntimeError("Web lab failed to start: " + first)
    url = first.strip().split()[-1]
    with sync_playwright() as pw:
     b=pw.chromium.launch(executable_path=os.environ.get('CHROMIUM_PATH'),args=['--no-sandbox'])
     p=b.new_page(viewport={'width':1400,'height':950})
     errors=[]
     p.on('pageerror',lambda e:errors.append(str(e)))
     # Browser instrumentation records actual buffer starts and whether the sound contains samples.
     p.add_init_script("""window.audioEvents=[];const start=AudioBufferSourceNode.prototype.start; AudioBufferSourceNode.prototype.start=function(...args){const data=this.buffer?.getChannelData(0); window.audioEvents.push(data?data.some(x=>Math.abs(x)>.001):false);return start.apply(this,args)};""")
     p.goto(url)
     def ready():p.locator('#btn-step:enabled').wait_for(timeout=5000)
     def step():p.click('#btn-step')
     def text(q):return p.locator(q).inner_text()
     def cnt():return p.evaluate('window.audioEvents.length')
     ready()
     n=cnt();step();assert cnt()==n+1 and p.evaluate('window.audioEvents.at(-1)')
     p.click('#btn-audio-toggle');n=cnt();step();assert cnt()==n
     p.click('#btn-audio-toggle');p.click('#btn-undo');assert text('#meta-step').startswith('1 /')
     print('Audio buffer / mute / undo: PASS')
     for i in range(10):
      p.locator('#program-select').select_option(index=i)
      for j in range(p.locator('.sample-chip').count()):
       el=p.locator('.sample-chip').nth(j);sample=el.inner_text();el.click();ready()
       result=p.evaluate("""()=>{let a=document.querySelector('#btn-step');for(let k=0;k<110&&!a.disabled;k++)a.click();return document.querySelector('#status-text').textContent}""")
       assert result==('ACEITO' if '✓' in sample else 'REJEITADO'),(i,sample,result)
     print('35 sample chips: PASS')
     p.select_option('#program-select','copy');ready()
     for i in range(4):step()
     assert '101' in text('#extra') and text('#status-text')=='ACEITO'
     p.click('#btn-undo');p.click('#btn-undo')
     assert text('#meta-head')=='2' and '10' in text('#extra')
     p.click('[data-tab="journal"]');p.locator('#journal-list > div').nth(0).click()
     assert text('#meta-head')=='0' and 'Ocupadas 0' in text('#extra')
     print('Multi-tape step, undo, journal rewind: PASS')
     p.select_option('#program-select','binary_inc');p.fill('#budget-input','2');ready()
     step();step();assert text('#status-text')=='LIMITE ATINGIDO'
     p.click('[data-tab="cpu"]');p.click('#btn-run-cpu');p.wait_for_timeout(200)
     assert 'Inconclusivo' in text('#cpu-output'),text('#cpu-output')
     p.click('#extend');ready()
     assert text('#meta-step').startswith('2 / 5002'),text('#meta-step')
     p.evaluate("""()=>{for(let i=0;i<8&&!document.querySelector('#btn-step').disabled;i++)document.querySelector('#btn-step').click()}""")
     assert text('#status-text')=='ACEITO' and '1100' in text('#span')
     print('Inconclusive comparison and resumable budget: PASS')
     p.click('[data-tab="bfs"]');p.click('#btn-run-bfs');p.wait_for_timeout(180);assert 'ACCEPTED' in text('#bfs-output')
     p.set_input_files('#tm-file-input',{'name':'left.tm','mimeType':'text/plain','buffer':b'tapes 2\nsigma 01\ngamma 01_\nq0 __ q0 11 LR'})
     p.fill('#tape-input','');ready()
     for i in range(45):step()
     assert text('#meta-head')=='-45' and '45' in text('#extra')
     p.click('#btn-undo');assert text('#meta-head')=='-44'
     print('Two heads passing viewport, negative and positive: PASS')
     assert not errors,errors
     print('No page errors')
finally:
    server.terminate()
    try:
        server.wait(timeout=5)
    except subprocess.TimeoutExpired:
        server.kill()
