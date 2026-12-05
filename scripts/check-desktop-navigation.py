#!/usr/bin/env python3
"""Native-frontend regression with synthetic data. Needs Python Playwright and a local Vite server."""
import argparse,json,shutil,subprocess
from pathlib import Path
from playwright.sync_api import sync_playwright,expect
root=Path(__file__).resolve().parents[1]
p=argparse.ArgumentParser(description=__doc__);p.add_argument('--url',default='http://127.0.0.1:4190');args=p.parse_args()
settings=json.loads(subprocess.check_output(['go','run','-buildvcs=false','scripts/ui-fixture.go'],cwd=root,text=True))
feeds=[{'id':n,'title':f'Synthetic feed {n:03}','feedUrl':f'https://example.org/{n}/feed','folderId':0,'unreadCount':100,'totalCount':100,'lastError':'','faviconFile':''}for n in range(1,101)]
fixture={'info':{'name':'RSSSplat','version':'0.3.0','dataDir':'./data','platform':'linux','arch':'amd64','portableMode':True},'folders':[],'feeds':feeds,'tags':[],'rules':[],'settings':settings,'languages':[{'code':'en_US','name':'English','direction':'ltr'}],'allUnread':10000,'starredCount':0,'cloudSync':{'enabled':False,'status':'Off','fileName':'','lastTitle':'','lastArticleId':0,'lastPosition':0}}
with sync_playwright() as pw:
 browser=pw.chromium.launch(executable_path=shutil.which('google-chrome'),headless=True)
 page=browser.new_page(viewport={'width':1440,'height':900});page.clock.install();errors=[];page.on('pageerror',lambda e:errors.append(str(e)))
 page.add_init_script('''(()=>{const fixture='''+json.dumps(fixture)+''';const data={};let activeRead=0;window.__deletedFeeds=[];window.__syncCalls=[];window.__queryCalls=[];window.__events={};window.runtime={EventsOn:(name,cb)=>{window.__events[name]=cb;return()=>{};}};let cfg=JSON.parse(localStorage.getItem('fixture-settings')||'null')||fixture.settings;window.go={app:{Service:new Proxy({},{get:(_,method)=>async(...args)=>{if(method==='GetWorkspace')return {...fixture,feeds:fixture.feeds.filter(f=>!window.__deletedFeeds.includes(f.id)).map(f=>({...f,unreadCount:data[f.id]?data[f.id].filter(a=>!a.isRead).length:f.unreadCount})),settings:cfg,customLocale:{}};if(method==='GetSettings')return cfg;if(method==='SaveSettings'){cfg=args[0];localStorage.setItem('fixture-settings',JSON.stringify(cfg));return cfg;}if(method==='QueryArticles'){window.__queryCalls.push(args[0]);let id=args[0].targetId||1;if(!data[id])data[id]=Array.from({length:id===2?1:100},(_,i)=>({id:id*1000+i+1,feedId:id,feedTitle:'Synthetic feed '+id,guid:''+(i+1),title:'Entry '+id+' / '+(i+1),url:'https://example.org/'+id+'/'+i,author:'',summary:'Synthetic text',contentHtml:(id===7?('A complete sentence about a reader, with all its original words preserved. ').repeat(60):'<p>Synthetic saved article.</p>'.repeat(60))+`<p><a href="https://media.example.org/sample.mp3">Podcast</a></p><video controls src="https://media.example.org/sample.mp4"></video><iframe src="https://www.youtube.com/embed/abcdefghijk"></iframe>`,publishedAt:1760000000-i*3600,fetchedAt:1760000000,isRead:false,isStarred:false,isDeleted:false,tags:[]}));return data[id].filter(a=>(!args[0].unreadOnly||!a.isRead||a.readHideAfter>Date.now()||(a.id===activeRead&&a.readHideAfter))&&(!args[0].readOnly||a.isRead));}if(['SyncFeed','SyncAllFeeds','SyncFolder'].includes(method)){window.__syncCalls.push({method,args});return new Promise((resolve,reject)=>{window.__finishRefresh=()=>{const summary={totalFeeds:1,succeeded:1,failed:0,newArticles:0,notifications:[]};window.__events['sync:done']?.(summary);resolve(summary);};window.__failRefresh=()=>reject(new Error('Offline refresh fixture'));});}if(method==='OpenReadArticle'){const until=Date.now()+180000;for(const articles of Object.values(data))for(const a of articles){if(a.id===activeRead&&a.readHideAfter)a.readHideAfter=until;if(a.id===args[0]){a.isRead=true;a.readHideAfter=until;}}activeRead=args[0];return until;}if(method==='LeaveReadArticle'){const until=Date.now()+180000;for(const articles of Object.values(data))for(const a of articles)if(a.id===args[0]&&a.readHideAfter)a.readHideAfter=until;if(activeRead===args[0])activeRead=0;return until;}if(method==='SetArticleRead'){await new Promise(r=>setTimeout(r,40));for(const articles of Object.values(data))for(const a of articles)if(a.id===args[0]){a.isRead=args[1];a.readHideAfter=0;}return;}if(method==='SetArticleStarred'){for(const articles of Object.values(data))for(const a of articles)if(a.id===args[0])a.isStarred=args[1];return;}if(method==='DeleteFeed'){window.__deletedFeeds.push(args[0]);return;}if(method==='GetReadingPosition')return 7000;if(method==='SaveReadingPosition')return;return {};}})}};})();''')
 page.route('https://www.youtube.com/**',lambda route:route.fulfill(status=200,content_type='text/html',body='<p>Embedded provider fixture</p>'))
 page.route('https://media.example.org/**',lambda route:route.fulfill(path='/tmp/rsssplat-android-tests/assets/'+route.request.url.rsplit('/',1)[1],content_type='audio/mpeg' if route.request.url.endswith('.mp3') else 'video/mp4'))
 page.goto(args.url);expect(page.locator('#tb-read-filter')).to_have_value('unread')
 page.locator('[data-nav-feed="1"]').click();expect(page.locator('[data-article-body="1001"]')).to_be_visible();expect(page.locator('[data-article-id="1001"]')).to_be_visible()
 expect(page.locator('[data-nav-feed="1"] .nav-count')).to_have_text('99')
 expect(page.locator('audio')).to_have_count(1);expect(page.locator('video')).to_have_count(1)
 expect(page.get_by_role('link',name='Watch embedded video in browser')).to_have_attribute('href','https://www.youtube.com/watch?v=abcdefghijk')
 for tag in ['audio','video']:
  player=page.locator(tag);player.evaluate('(e)=>e.play()');page.wait_for_function('(tag)=>{const e=document.querySelector(tag);return e.currentTime>0.1&&!e.paused}',arg=tag);player.evaluate('(e)=>e.pause()')
 # A subscription starts at the title, even with a nonzero saved reading position.
 pane=page.locator('.reader-pane');assert pane.evaluate('(e)=>e.scrollTop')==0
 header=page.locator('.reader-header').bounding_box();assert header['y']>=pane.bounding_box()['y']
 page.locator('[data-article-id="1002"]').click();expect(page.locator('[data-article-body="1002"]')).to_be_visible()
 page.locator('[data-article-id="1002"]').focus();page.keyboard.press('k');expect(page.locator('[data-article-body="1001"]')).to_be_visible()
 page.keyboard.press('j');expect(page.locator('[data-article-body="1002"]')).to_be_visible()
 page.clock.fast_forward(179000);expect(page.locator('[data-article-id="1001"]')).to_be_visible()
 page.clock.fast_forward(2000);expect(page.locator('[data-article-id="1001"]')).to_have_count(0);expect(page.locator('[data-article-body="1002"]')).to_be_visible()
 print('PASS: fresh subscription starts at title; keyboard Previous/Next retains read entries for three minutes and expires only the entry left behind')
 result=page.evaluate("""async()=>{const {spacePlainArticle}=await import('/src/article_paragraphs.ts');const plain=('A complete sentence about a reader, with all its original words preserved. ').repeat(60);const body=document.createElement('div');body.textContent=plain;spacePlainArticle(body);const structured=document.createElement('div');structured.innerHTML='<h2>Heading</h2><p>'+plain+'</p>';const original=structured.innerHTML;spacePlainArticle(structured);return {paragraphs:body.children.length,preserved:body.textContent===plain,structured:structured.innerHTML===original};}""")
 assert result['paragraphs']>3 and result['preserved'] and result['structured'],result
 print('PASS: unstructured article gains paragraphs with every character preserved; authored heading and paragraph markup stays intact')
 page.locator('#tb-read-filter').select_option('read');expect(page.locator('[data-article-id="1001"]')).to_be_visible();expect(page.locator('.article-row')).to_have_count(2)
 page.locator('#tb-read-filter').select_option('all');expect(page.locator('.article-row')).to_have_count(100)
 page.locator('#tb-read-filter').select_option('unread');expect(page.locator('.article-row')).to_have_count(99)
 page.locator('[data-nav-feed="2"]').click();expect(page.locator('[data-article-body="2001"]')).to_be_visible();expect(page.locator('.article-row')).to_have_count(1)
 page.locator('[data-read="2001"]').click();expect(page.locator('[data-article-id="2001"]')).to_be_visible();expect(page.locator('[data-read="2001"]')).to_have_attribute('data-isread','0')
 page.locator('[data-read="2001"]').click();expect(page.locator('.article-row')).to_have_count(0);expect(page.locator('[data-article-body="2001"]')).to_be_visible()
 page.locator('#tb-settings').click();expect(page.locator('#chk-hide-read')).to_be_checked();page.locator('#chk-hide-read').uncheck();page.wait_for_timeout(200);page.locator('#tb-settings').click();expect(page.locator('[data-article-id="2001"]')).to_be_visible();page.reload();expect(page.locator('#tb-read-filter')).to_have_value('all')
 page.locator('#tb-settings').click();expect(page.locator('#set-interval')).to_have_value('60');page.locator('#chk-refresh-wifi').check();page.wait_for_timeout(200);page.reload();page.locator('#tb-settings').click();expect(page.locator('#chk-refresh-wifi')).to_be_checked();expect(page.locator('#set-interval')).to_have_value('60');print('PASS: hourly interval and Wi-Fi-only setting survive save/reload');page.locator('#chk-hide-read').check();page.wait_for_timeout(200);page.reload();expect(page.locator('#tb-read-filter')).to_have_value('unread')
 # Card and magazine modals must retain a readable article and correct read toggle after hiding its row.
 for mode,selector in [(4,'[data-card-id]'),(5,'[data-mag-id]')]:
  page.locator('#tb-read-filter').select_option('unread');page.locator('[data-nav-feed="3"]').click();page.locator(f'[data-view-mode="{mode}"]').click()
  page.locator(selector).first.click();expect(page.locator('.modal-backdrop [data-read]')).to_have_attribute('data-isread','1')
  page.locator('.modal-backdrop [data-read]').click();expect(page.locator('.modal-backdrop [data-read]')).to_have_attribute('data-isread','0')
  page.locator('[data-close-modal]').click()
 page.locator('[data-view-mode="3"]').click();page.screenshot(path='/tmp/rsssplat-desktop-unread.png')
 print('PASS: default unread list, delayed hiding/immediate counts, Read/All switching, last-entry reader retention, manual read reversal, saved preference, CSP-authorized MP3/MP4 playback and iframe watch fallback')
 page.locator('[data-nav-feed="7"]').click();expect(page.locator('[data-article-body="7001"] > p').first).to_be_visible()
 assert page.locator('[data-article-body="7001"] > p').count()>3
 assert page.locator('.reader-pane').evaluate('(e)=>e.scrollTop')==0
 page.screenshot(path='/tmp/rss-v0310-reading.png')
 page.locator('#tb-read-filter').select_option('all');feed=page.locator('[data-nav-feed="80"]');feed.scroll_into_view_if_needed();feed.click();expect(page.locator('[data-article-id="80001"]')).to_be_visible()
 sidebar=page.locator('.sidebar');top=sidebar.evaluate('(e)=>e.scrollTop');assert top>500
 page.locator('[data-article-id="80003"]').click();expect(page.locator('[data-article-body="80003"]')).to_be_visible();assert abs(sidebar.evaluate('(e)=>e.scrollTop')-top)<2
 page.locator('[data-star="80003"]').click();expect(page.locator('[data-star="80003"]')).to_have_attribute('data-starred','1');assert abs(sidebar.evaluate('(e)=>e.scrollTop')-top)<2
 page.locator('[data-read="80003"]').click();expect(page.locator('[data-read="80003"]')).to_have_attribute('data-isread','0');assert abs(sidebar.evaluate('(e)=>e.scrollTop')-top)<2
 row=page.locator('[data-article-id="80070"]');row.scroll_into_view_if_needed();list_top=page.locator('.article-list-pane').evaluate('(e)=>e.scrollTop');row.focus();page.keyboard.press('Enter');expect(page.locator('[data-article-body="80070"]')).to_be_visible();assert abs(sidebar.evaluate('(e)=>e.scrollTop')-top)<2;assert abs(page.locator('.article-list-pane').evaluate('(e)=>e.scrollTop')-list_top)<2
 page.locator('#tb-toggle-sidebar').click();page.locator('#tb-toggle-sidebar').click();assert abs(sidebar.evaluate('(e)=>e.scrollTop')-top)<2
 page.locator('[data-article-id="80071"]').click();page.locator('[data-nav-feed="81"]').click();expect(page.locator('[data-article-body="81001"]')).to_be_visible();expect(page.locator('[data-nav-feed="81"]')).to_have_class(__import__('re').compile('active'))
 # Every desktop listing needs a visible absolute date, including filtered searches.
 for mode in [2,3,4,6]:
  page.locator(f'[data-view-mode="{mode}"]').click()
  dates=page.locator('time.article-row-time');expect(dates.first).to_be_visible()
  assert '2025' in dates.first.inner_text(),(mode,dates.first.inner_text())
  assert dates.first.get_attribute('datetime').startswith('2025-')
  assert dates.first.get_attribute('title')
 for mode in [1,5]:
  page.locator(f'[data-view-mode="{mode}"]').click()
  expect(page.locator('.reader-timestamp' if mode==1 else '.magazine-row .article-row-meta').first).to_contain_text('2025')
 page.locator('[data-view-mode="3"]').click();page.locator('#tb-search').fill('Entry')
 page.wait_for_timeout(500);expect(page.locator('time.article-row-time').first).to_contain_text('2025')
 formats=page.evaluate("""async()=>{const m=await import('/src/format.ts');return ['full','iso','us','eu'].map(f=>m.formatArticleListDate(1760000000,f))}""")
 assert all('2025' in value and ':' in value for value in formats),formats
 # Verify article sources from All Items and discoverable per-subscription deletion.
 page.locator('[data-view-mode="3"]').click();page.locator('#tb-search').fill('')
 page.locator('[data-nav-smart="all"]').click();expect(page.locator('.reader-byline').first).to_contain_text('Synthetic feed 1')
 page.wait_for_timeout(300);page.locator('[data-nav-feed="81"]').click();expect(page.locator('[data-nav-feed="81"]')).to_have_class(__import__('re').compile('active'));expect(page.locator('.reader-byline').first).to_contain_text('Synthetic feed 81')
 actions=page.locator('[data-feed-actions="81"]');actions.click()
 expect(page.get_by_role('menu')).to_be_visible();page.get_by_role('menuitem',name='Delete Feed',exact=True).click()
 expect(page.get_by_role('dialog')).to_contain_text('Synthetic feed 081');page.locator('#cfm-no').click()
 assert page.evaluate('window.__deletedFeeds')==[]
 actions.focus();page.keyboard.press('Enter');expect(page.get_by_role('menu')).to_be_visible()
 page.get_by_role('menuitem',name='Delete Feed',exact=True).click();page.locator('#cfm-yes').click()
 expect(page.locator('[data-nav-feed="81"]')).to_have_count(0);expect(page.locator('[data-nav-feed="80"]')).to_have_count(1)
 assert page.evaluate('window.__deletedFeeds')==[81]
 expect(page.locator('[data-nav-smart="all"]')).to_have_class(__import__('re').compile('active'))
 print('PASS: All Items subscription byline, visible subscription menus, keyboard opening, cancel, confirm and return to All Items')
 print('PASS: absolute dates across all six desktop layouts and search results; timestamp-format settings retained')
 # Drive real mouse/touch gestures through the top-edge refresh handle and service adapter.
 page.locator('[data-nav-feed="80"]').click();page.locator('[data-view-mode="3"]').click()
 def calls():return page.evaluate('window.__syncCalls.length')
 def drag(dx=0,dy=130,cancel=False,retract=False):
  handle=page.locator('.pull-refresh-handle');handle.scroll_into_view_if_needed();box=handle.bounding_box();x=box['x']+box['width']/2;y=box['y']+8
  page.mouse.move(x,y);page.mouse.down();page.mouse.move(x+dx,y+dy,steps=8)
  if retract:page.mouse.move(x,y+30,steps=4)
  if cancel:handle.dispatch_event('pointercancel',{'pointerId':1})
  page.mouse.up()
 def finish():
  page.evaluate('window.__finishRefresh()');expect(page.locator('.pull-refresh-handle')).not_to_have_attribute('aria-busy','true');expect(page.locator('#sync-bar')).to_have_class(__import__('re').compile('hidden'))
 drag(dy=50);assert calls()==0
 drag(cancel=True);assert calls()==0
 drag(dx=100,dy=10);assert calls()==0
 drag(retract=True);assert calls()==0
 drag();expect(page.locator('.pull-refresh-handle')).to_have_attribute('aria-busy','true');assert calls()==1
 assert page.evaluate('window.__syncCalls[0]')=={'method':'SyncFeed','args':[80]}
 drag();assert calls()==1
 queries=page.evaluate('window.__queryCalls.length');finish();assert page.evaluate('window.__queryCalls.length')>queries
 pane=page.locator('.article-list-pane');pane.evaluate('(e)=>e.scrollTop=200')
 page.locator('.pull-refresh-handle').dispatch_event('pointerdown',{'pointerId':99,'isPrimary':True,'button':0,'clientX':400,'clientY':100})
 page.locator('.pull-refresh-handle').dispatch_event('pointermove',{'pointerId':99,'isPrimary':True,'clientX':400,'clientY':240})
 page.locator('.pull-refresh-handle').dispatch_event('pointerup',{'pointerId':99,'isPrimary':True,'clientX':400,'clientY':240});assert calls()==1
 page.locator('[data-nav-smart="all"]').click();drag();assert calls()==2;assert page.evaluate('window.__syncCalls[1].method')=='SyncAllFeeds'
 page.evaluate('window.__failRefresh()');expect(page.locator('.pull-refresh-handle')).not_to_have_attribute('aria-busy','true');expect(page.locator('#sync-bar')).to_have_class(__import__('re').compile('hidden'))
 drag();assert calls()==3;finish()
 for mode in [1,2,4,5,6]:
  page.locator(f'[data-view-mode="{mode}"]').click();before=calls();drag();assert calls()==before+1;finish()
 page.locator('[data-view-mode="3"]').click();before=calls();page.locator('.pull-refresh-handle').focus();page.keyboard.press('Enter');assert calls()==before+1;finish()
 # A touch drag uses the same pointer path without invoking browser panning.
 box=page.locator('.pull-refresh-handle').bounding_box();x=box['x']+box['width']/2;y=box['y']+8;before=calls();cdp=page.context.new_cdp_session(page)
 cdp.send('Input.dispatchTouchEvent',{'type':'touchStart','touchPoints':[{'x':x,'y':y}]})
 for n in range(1,9):cdp.send('Input.dispatchTouchEvent',{'type':'touchMove','touchPoints':[{'x':x,'y':y+130*n/8}]})
 cdp.send('Input.dispatchTouchEvent',{'type':'touchEnd','touchPoints':[]});assert calls()==before+1;finish()
 page.screenshot(path='/tmp/rsssplat-desktop-pull.png')
 print('PASS: mouse/touch pull refresh in all six layouts, feed versus All Items scopes, completion reload, cancellation/retraction, scrolled-list guard, busy guard, failure recovery and keyboard fallback')
 assert not errors,errors
 print('PASS: sidebar and article-list positions, keyboard selection, read/star updates, collapse/reopen and fast feed switching')
 browser.close()
