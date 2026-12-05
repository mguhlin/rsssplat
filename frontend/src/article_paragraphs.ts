// Some feeds provide a long text run with no paragraph markup. Add reading
// breaks to those runs only; authored paragraphs, headings, lists and code stay intact.
export function spacePlainArticle(body:HTMLElement):void {
  const structured=body.querySelector('h1,h2,h3,h4,h5,h6,ul,ol,pre,blockquote,table,div,section,article');
  const paragraphs=[...body.querySelectorAll('p')].filter(p=>(p.textContent||'').trim());
  if(structured)return;
  if(typeof Intl.Segmenter!=='function')return;
  const segmenter=new Intl.Segmenter(document.documentElement.lang||'en',{granularity:'sentence'});
  const nodes=[...body.childNodes,...(paragraphs.length===1?[...paragraphs[0].childNodes]:[])];
  for(const node of nodes){
    if(node.nodeType!==Node.TEXT_NODE||(node.textContent||'').length<1000)continue;
    const sentences=[...segmenter.segment(node.textContent!)].map(s=>s.segment);
    if(sentences.length<4)continue;
    const chunks:string[]=[];let chunk='';
    for(const sentence of sentences){chunk+=sentence;if(chunk.length>=450){chunks.push(chunk);chunk='';}}
    if(chunk){if(chunks.length&&chunk.length<150)chunks[chunks.length-1]+=chunk;else chunks.push(chunk);}
    if(chunks.length<2)continue;
    const replacement=document.createDocumentFragment();
    for(const text of chunks){const p=document.createElement('p');p.textContent=text;replacement.appendChild(p);}
    if(node.parentElement?.tagName==='P'&&node.parentElement.childNodes.length===1)node.parentElement.replaceWith(replacement);
    else if(node.parentElement?.tagName!=='P')node.replaceWith(replacement);
  }
}
