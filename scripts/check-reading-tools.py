#!/usr/bin/env python3
"""Native-frontend regression with synthetic data. Needs Python Playwright and a local Vite server."""
import argparse,json,shutil,subprocess
from pathlib import Path
from playwright.sync_api import sync_playwright,expect
root=Path(__file__).resolve().parents[1]
p=argparse.ArgumentParser(description=__doc__);p.add_argument('--url',default='http://127.0.0.1:4190');args=p.parse_args()
settings=json.loads(subprocess.check_output(['go','run','-buildvcs=false','scripts/ui-fixture.go'],cwd=root,text=True))
feeds=[{'id':n,'title':f'Synthetic feed {n:03}','feedUrl':f'https://example.org/{n}/feed','folderId':0,'unreadCount':100,'totalCount':100,'lastError':'','faviconFile':''}for n in range(1,101)]
fixture={'info':{'name':'RSSSplat','version':'0.3.0','dataDir':'./data','platform':'linux','arch':'amd64','portableMode':True},'folders':[{'id':9,'name':'Existing group','expanded':True,'parentId':0}],'feeds':feeds,'tags':[],'rules':[],'settings':settings,'languages':[{'code':'en_US','name':'English','direction':'ltr'}],'allUnread':10000,'starredCount':0,'cloudSync':{'enabled':False,'status':'Off','fileName':'','lastTitle':'','lastArticleId':0,'lastPosition':0}}
feeds[0]['folderId']=9
with sync_playwright() as pw:
 browser=pw.chromium.launch(executable_path=shutil.which('google-chrome'),headless=True)
 page=browser.new_page(viewport={'width':1440,'height':900});page.clock.install();errors=[];page.on('pageerror',lambda e:errors.append(str(e)))
 page.add_init_script('''(()=>{const fixture='''+json.dumps(fixture)+''';const data={};let activeRead=0;window.__deletedFeeds=[];window.__syncCalls=[];window.__queryCalls=[];window.__events={};window.runtime={EventsOn:(name,cb)=>{window.__events[name]=cb;return()=>{};}};let cfg=JSON.parse(localStorage.getItem('fixture-settings')||'null')||fixture.settings;window.go={app:{Service:new Proxy({},{get:(_,method)=>async(...args)=>{if(method==='GetWorkspace')return {...fixture,feeds:fixture.feeds.filter(f=>!window.__deletedFeeds.includes(f.id)).map(f=>({...f,unreadCount:data[f.id]?data[f.id].filter(a=>!a.isRead).length:f.unreadCount})),settings:cfg,customLocale:{}};if(method==='GetSettings')return cfg;if(method==='SaveSettings'){cfg=args[0];localStorage.setItem('fixture-settings',JSON.stringify(cfg));return cfg;}if(method==='QueryArticles'){window.__queryCalls.push(args[0]);let id=args[0].targetId||1;if(!data[id])data[id]=Array.from({length:id===2?1:100},(_,i)=>({id:id*1000+i+1,feedId:id,feedTitle:'Synthetic feed '+id,guid:''+(i+1),title:'Entry '+id+' / '+(i+1),url:'https://example.org/'+id+'/'+i,author:'',summary:'Synthetic text',contentHtml:(id===7?('A complete sentence about a reader, with all its original words preserved. ').repeat(60):'<p>Synthetic saved article.</p>'.repeat(60))+`<p><a href="https://media.example.org/sample.mp3">Podcast</a></p><video controls src="https://media.example.org/sample.mp4"></video><iframe src="https://www.youtube.com/embed/abcdefghijk"></iframe>`,publishedAt:1760000000-i*3600,fetchedAt:1760000000,isRead:false,isStarred:false,isDeleted:false,tags:[]}));return data[id].filter(a=>(!args[0].unreadOnly||!a.isRead||a.readHideAfter>Date.now()||(a.id===activeRead&&a.readHideAfter))&&(!args[0].readOnly||a.isRead));}if(['SyncFeed','SyncAllFeeds','SyncFolder'].includes(method)){window.__syncCalls.push({method,args});return new Promise((resolve,reject)=>{window.__finishRefresh=()=>{const summary={totalFeeds:1,succeeded:1,failed:0,newArticles:0,notifications:[]};window.__events['sync:done']?.(summary);resolve(summary);};window.__failRefresh=()=>reject(new Error('Offline refresh fixture'));});}if(method==='OpenReadArticle'){const until=Date.now()+180000;for(const articles of Object.values(data))for(const a of articles){if(a.id===activeRead&&a.readHideAfter)a.readHideAfter=until;if(a.id===args[0]){a.isRead=true;a.readHideAfter=until;}}activeRead=args[0];return until;}if(method==='LeaveReadArticle'){const until=Date.now()+180000;for(const articles of Object.values(data))for(const a of articles)if(a.id===args[0]&&a.readHideAfter)a.readHideAfter=until;if(activeRead===args[0])activeRead=0;return until;}if(method==='SetArticleRead'){await new Promise(r=>setTimeout(r,40));for(const articles of Object.values(data))for(const a of articles)if(a.id===args[0]){a.isRead=args[1];a.readHideAfter=0;}return;}if(method==='SetArticleStarred'){for(const articles of Object.values(data))for(const a of articles)if(a.id===args[0])a.isStarred=args[1];return;}if(method==='DeleteFeed'){window.__deletedFeeds.push(args[0]);return;}if(method==='GetReadingPosition')return 7000;if(method==='SaveReadingPosition')return;return {};}})}};})();''')
 page.route('https://www.youtube.com/**',lambda route:route.fulfill(status=200,content_type='text/html',body='<p>Embedded provider fixture</p>'))
 page.route('https://media.example.org/**',lambda route:route.fulfill(path='/tmp/rsssplat-android-tests/assets/'+route.request.url.rsplit('/',1)[1],content_type='audio/mpeg' if route.request.url.endswith('.mp3') else 'video/mp4'))
 page.goto(args.url)
 expect(page.locator('[data-nav-folder="9"]')).to_be_visible();expect(page.locator('.folder-block [data-nav-feed="1"]')).to_have_count(0)
 page.locator('[data-toggle-folder="9"]').click();expect(page.locator('.folder-block [data-nav-feed="1"]')).to_be_visible()
 page.reload();expect(page.locator('.folder-block [data-nav-feed="1"]')).to_have_count(0)
 toggle=page.locator('[data-toggle-folder="9"]');toggle.focus();page.keyboard.press('Space');expect(toggle).to_have_attribute('aria-expanded','true');expect(page.locator('.folder-block [data-nav-feed="1"]')).to_be_visible()
 page.keyboard.press('Space');expect(toggle).to_have_attribute('aria-expanded','false');expect(page.locator('.folder-block [data-nav-feed="1"]')).to_have_count(0)
 page.evaluate("""()=>{
 const old=window.go.app.Service;let folders=[],moves={},speech={articleId:0,active:false,paused:false,error:''};window.__speechCalls=[];
 window.go.app.Service=new Proxy(old,{get(target,key){return async(...args)=>{
 if(key==='GetWorkspace'){const w=await old.GetWorkspace();return {...w,folders,feeds:w.feeds.map(f=>({...f,folderId:moves[f.id]||0}))};}
 if(key==='CreateFolder'){const f={id:folders.length+1,name:args[0],parentId:0,expanded:true};folders.push(f);return f;}
 if(key==='RenameFolder'){folders.find(f=>f.id===args[0]).name=args[1];return;}
 if(key==='SetReadByScope'){window.__folderReadCalls??=[];window.__folderReadCalls.push(args);return 100;}
 if(key==='SetFolderExpanded'){folders.find(f=>f.id===args[0]).expanded=args[1];return;}
 if(key==='MoveFeedsToFolder'){let folderId=args[1];if(args[2]){if(folders.some(f=>f.name.toLowerCase()===args[2].trim().toLowerCase()))throw Error('A folder with that name already exists.');folderId=Math.max(0,...folders.map(f=>f.id))+1;folders.push({id:folderId,name:args[2].trim(),expanded:true,parentId:0});}for(const id of args[0])moves[id]=folderId;window.__bulkMoves??=[];window.__bulkMoves.push(args);return folders.find(f=>f.id===folderId)||{id:0};}
 if(key==='UpdateFeed'){moves[args[0].id]=args[0].folderId;return;}
 if(key==='DeleteFolder'){folders=folders.filter(f=>f.id!==args[0]);for(const id in moves)if(moves[id]===args[0])moves[id]=0;return;}
 if(key==='SpeakArticle'){window.__speechCalls.push([key,...args]);if(window.__failSpeech)throw new Error('Install an offline voice');speech={articleId:args[0],active:true,paused:false,error:''};return;}
 if(key==='PauseSpeech'){window.__speechCalls.push([key,...args]);speech.paused=args[0];return;}
 if(key==='StopSpeech'){window.__speechCalls.push([key]);speech={articleId:0,active:false,paused:false,error:''};return;}
 if(key==='GetSpeechState')return speech;
 return old[key](...args);
 };}});
 }""")
 page.locator('#organize-feeds').click();expect(page.locator('#move-selected-feeds')).to_be_disabled()
 page.locator('[data-select-feed="2"]').check();page.locator('[data-select-feed="3"]').check();page.locator('#move-selected-feeds').click()
 page.locator('#move-new-folder').fill('Topic on the fly');page.locator('[data-save]').click()
 expect(page.locator('.folder-block [data-nav-feed="2"]')).to_have_count(0);page.locator('[data-toggle-folder="1"]').click();expect(page.locator('.folder-block [data-nav-feed="2"]')).to_be_visible();expect(page.locator('.folder-block [data-nav-feed="3"]')).to_be_visible()
 assert page.evaluate('window.__bulkMoves[0]')==[[2,3],0,'Topic on the fly']
 page.locator('[data-select-feed="4"]').check();page.locator('[data-select-feed="5"]').click(modifiers=['Shift']);assert page.locator('[data-select-feed]:checked').count()==2
 page.locator('#move-selected-feeds').click();page.locator('[data-cancel]').click();assert page.locator('[data-select-feed]:checked').count()==2
 page.locator('#clear-feed-selection').click();page.locator('#select-all-feeds').click();assert page.locator('[data-select-feed]:checked').count()==100
 page.locator('#clear-feed-selection').click();page.locator('#organize-done').click()
 # Ctrl/Cmd click is also a multi-selection route without opening an article.
 page.locator('[data-nav-feed="6"]').click(modifiers=['Control']);page.locator('[data-nav-feed="7"]').click(modifiers=['Control']);assert page.locator('[data-select-feed]:checked').count()==2
 page.locator('#move-selected-feeds').click();page.locator('#move-folder').select_option('1');expect(page.locator('#new-folder-field')).not_to_be_visible();page.locator('[data-save]').click();page.locator('#organize-done').click()
 page.locator('[data-folder-actions="1"]').click();page.get_by_role('menuitem',name='Delete Folder (keep feeds)',exact=True).click()
 page.locator('#tb-add-folder').click();page.locator('#fld-name').fill('Science & learning');page.locator('#fld-ok').click()
 expect(page.locator('[data-nav-folder="1"]')).to_contain_text('Science & learning')
 page.locator('[data-feed-actions="1"]').click();page.get_by_role('menuitem',name='Move to folder…',exact=True).click();page.locator('#move-folder').select_option('1');page.locator('[data-save]').click()
 expect(page.locator('.folder-block [data-nav-feed="1"]')).to_have_count(0);page.locator('[data-toggle-folder="1"]').click();expect(page.locator('.folder-block [data-nav-feed="1"]')).to_be_visible()
 page.locator('[data-folder-actions="1"]').click();page.get_by_role('menuitem',name='Rename Folder…',exact=True).click();page.locator('#rnf-name').fill('Research');page.locator('#rnf-ok').click()
 expect(page.locator('[data-nav-folder="1"]')).to_contain_text('Research')
 page.locator('[data-toggle-folder="1"]').click();expect(page.locator('.folder-block [data-nav-feed="1"]')).to_have_count(0)
 page.locator('[data-toggle-folder="1"]').click();page.locator('[data-nav-feed="1"]').click()
 for read,label in [(True,'Mark Folder as Read'),(False,'Mark Folder as Unread')]:
  page.locator('[data-folder-actions="1"]').click();page.get_by_role('menuitem',name=label,exact=True).click();page.wait_for_timeout(50)
  assert page.evaluate('window.__folderReadCalls.at(-1)')==['folder',1,'',read]
  expect(page.locator('.folder-block [data-nav-feed="1"]')).to_be_visible()
 page.locator('[data-speak="1001"]').click();expect(page.locator('[data-speech-bar]')).to_be_visible();expect(page.locator('[data-speech-status]')).to_have_text('Reading aloud')
 page.locator('[data-speech-pause]').click();expect(page.locator('[data-speech-pause]')).to_have_text('Resume');page.locator('[data-speech-pause]').click();expect(page.locator('[data-speech-pause]')).to_have_text('Pause')
 page.locator('[data-speech-rate]').select_option('1.5');page.wait_for_timeout(100)
 assert page.evaluate('window.__speechCalls.at(-1)')==['SpeakArticle',1001,1.5]
 page.locator('[data-star="1001"]').click();expect(page.locator('[data-speech-bar]')).to_be_visible()
 page.locator('[data-article-id="1002"]').click();expect(page.locator('[data-speech-bar]')).not_to_be_visible()
 page.locator('[data-speak="1002"]').click();expect(page.locator('[data-speech-bar]')).to_be_visible();page.locator('[data-article-id="1002"]').focus();page.keyboard.press('j');expect(page.locator('[data-speech-bar]')).not_to_be_visible()
 page.locator('[data-speak="1003"]').click();expect(page.locator('[data-speech-bar]')).to_be_visible();page.locator('[data-speech-stop]').click();expect(page.locator('[data-speech-bar]')).not_to_be_visible()
 for mode,selector in [(4,'[data-card-id]'),(5,'[data-mag-id]')]:
  page.locator(f'[data-view-mode="{mode}"]').click();page.locator(selector).first.click();modal=page.get_by_role('dialog');modal.locator('[data-speak]').click();expect(modal.locator('[data-speech-bar]')).to_be_visible();modal.locator('[data-speech-pause]').click();expect(modal.locator('[data-speech-pause]')).to_have_text('Resume');modal.locator('[data-close-modal]').click();expect(page.locator('[data-speech-bar]')).not_to_be_visible()
 page.locator('[data-view-mode="3"]').click();page.locator('[data-article-id]').first.click();page.evaluate('window.__failSpeech=true');page.locator('[data-speak]').first.click();expect(page.locator('.toast').last).to_contain_text('Install an offline voice');expect(page.locator('[data-speech-bar]')).not_to_be_visible()
 page.evaluate('window.__failSpeech=false');page.locator('[data-speak]').first.click();expect(page.locator('[data-speech-bar]')).to_be_visible()
 page.screenshot(path='/tmp/rsssplat-v0311-desktop.png')
 page.locator('[data-folder-actions="1"]').click();page.get_by_role('menuitem',name='Delete Folder (keep feeds)',exact=True).click();expect(page.locator('[data-nav-folder="1"]')).to_have_count(0);expect(page.locator('[data-nav-feed="1"]')).to_be_visible()
 assert not errors,errors
 print('PASS: desktop multi-select, Shift ranges/Ctrl selection, select all/clear/cancel, create-on-the-fly batch moves and existing-folder moves; folder create/move/rename, collapsed defaults, expansion retained across refresh, read/unread actions and delete-keep-feeds; read-aloud start/pause/resume/speed/stop, rerender retention, keyboard/mouse navigation cancellation, modal controls and missing-engine recovery')
 browser.close()
