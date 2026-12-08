import { api } from './bridge';
import { th, t } from './i18n';

// One serial queue prevents a late Start/Pause from restarting a stopped article.
export class ReadAloud {
  private id = 0;
  private paused = false;
  private active = false;
  private rate = 1;
  private queue = Promise.resolve();
  private epoch = 0;
  constructor(private notify:(message:string)=>void) {
    try { this.rate = Number(localStorage.getItem('speech-rate')) || 1; } catch {}
    if (![0.75,1,1.25,1.5,2].includes(this.rate)) this.rate=1;
    window.setInterval(()=>{if(this.active)void this.poll();},700);
    window.addEventListener('pagehide',()=>{void this.stop();});
  }
  private run(action:()=>Promise<void>):Promise<void> {
    this.queue=this.queue.then(action).catch(error=>this.notify(String(error)));
    return this.queue;
  }
  start(id:number):void {
    ++this.epoch;this.id=id;
    void this.run(async()=>{
      this.id=id;this.active=false;this.paint();
      await api.SpeakArticle(id,this.rate);
      this.id=id;this.active=true;this.paused=false;this.paint();
    });
  }
  stop():Promise<void> {
    if(!this.active&&this.id===0)return this.queue;
    ++this.epoch;this.active=false;this.id=0;this.paused=false;this.paint();
    return this.run(async()=>{await api.StopSpeech();this.active=false;this.id=0;this.paint();});
  }
  leave(id?:number|null):void {if(this.id&&id!==this.id)void this.stop();}
  markup():string {
    return `<div class="read-aloud-bar" data-speech-bar hidden>
      <span role="status" data-speech-status></span>
      <button type="button" class="btn" data-speech-pause>${th('Pause')}</button>
      <button type="button" class="btn" data-speech-stop>${th('Stop')}</button>
      <label>${th('Speech speed')} <select data-speech-rate aria-label="${th('Speech speed')}">
        ${[0.75,1,1.25,1.5,2].map(rate=>`<option value="${rate}" ${rate===this.rate?'selected':''}>${rate}×</option>`).join('')}
      </select></label>
    </div>`;
  }
  mount(root:HTMLElement):void {
    root.querySelector('[data-speech-pause]')?.addEventListener('click',()=>{void this.run(async()=>{await api.PauseSpeech(!this.paused);this.paused=!this.paused;this.paint();});});
    root.querySelector('[data-speech-stop]')?.addEventListener('click',()=>{void this.stop();});
    root.querySelector<HTMLSelectElement>('[data-speech-rate]')?.addEventListener('change',e=>{
      this.rate=Number((e.target as HTMLSelectElement).value);
      try{localStorage.setItem('speech-rate',String(this.rate));}catch{}
      if(this.id)this.start(this.id);
    });
    this.paint();
  }
  private paint():void {
    document.querySelectorAll<HTMLElement>('[data-speech-bar]').forEach(bar=>{
      bar.hidden=!this.active;
      bar.querySelector<HTMLSelectElement>('[data-speech-rate]')!.value=String(this.rate);
      bar.querySelector('[data-speech-status]')!.textContent=t(this.paused?'Read aloud paused':'Reading aloud');
      bar.querySelector('[data-speech-pause]')!.textContent=t(this.paused?'Resume':'Pause');
    });
  }
  private async poll():Promise<void> {
    const epoch=this.epoch;
    try {
      const state=await api.GetSpeechState();
      if(epoch!==this.epoch)return;
      this.active=state.active;this.paused=state.paused;
      if(!state.active){this.id=0;if(state.error)this.notify(t(state.error));}
      this.paint();
    } catch {if(epoch===this.epoch){this.active=false;this.id=0;this.paint();}}
  }
}
