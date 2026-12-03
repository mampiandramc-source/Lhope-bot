const norm=s=>(s||"").normalize("NFD").replace(/[\u0300-\u036f]/g,"").toLocaleLowerCase().replace(/\s+/g," ").trim();
function visible(e){const r=e.getBoundingClientRect(),s=getComputedStyle(e);return r.width>0&&r.height>0&&r.bottom>0&&r.top<innerHeight&&s.display!=="none"&&s.visibility!=="hidden"&&Number(s.opacity)!==0;}
function clickText(term){const t=norm(term);const all=[...document.querySelectorAll("body *")].filter(e=>visible(e)&&e.children.length===0&&norm(e.innerText||e.textContent).includes(t));all.sort((a,b)=>(a.innerText||a.textContent||"").length-(b.innerText||b.textContent||"").length);if(!all.length)return false;let n=all[0];for(let i=0;i<7&&n;i++,n=n.parentElement){if(n.matches?.('a,button,[role="button"],[onclick],input[type="button"],input[type="submit"]')){n.click();return true;}}all[0].click();return true;}
function locateArrow(){
 const upper=[...document.querySelectorAll("body *")].filter(e=>visible(e)&&norm(e.innerText||e.textContent).includes(norm("Ouvrez le profil et suivez-le"))).sort((a,b)=>(a.innerText||a.textContent||"").length-(b.innerText||b.textContent||"").length)[0];
 const lower=[...document.querySelectorAll("body *")].filter(e=>visible(e)&&norm(e.innerText||e.textContent).includes(norm("Confirmez votre abonnement"))).sort((a,b)=>(a.innerText||a.textContent||"").length-(b.innerText||b.textContent||"").length)[0];
 if(!upper||!lower)return false;const top=upper.getBoundingClientRect().bottom,bottom=lower.getBoundingClientRect().top;if(bottom<=top)return false;
 const links=[...document.querySelectorAll('a[href]')].filter(a=>visible(a)&&/instagram\.com|instagr\.am/i.test(a.href));let target=links.find(a=>{const r=a.getBoundingClientRect(),y=(r.top+r.bottom)/2;return y>=top&&y<=bottom;});
 if(!target){const mid=(top+bottom)/2;target=[...document.querySelectorAll('button,[role="button"],[onclick],[tabindex]')].filter(visible).map(e=>({e,r:e.getBoundingClientRect()})).filter(x=>(x.r.top+x.r.bottom)/2>=top&&(x.r.top+x.r.bottom)/2<=bottom).sort((a,b)=>Math.abs((a.r.top+a.r.bottom)/2-mid)-Math.abs((b.r.top+b.r.bottom)/2-mid))[0]?.e;}
 if(!target)return false;target.scrollIntoView({block:"center"});target.click();return true;
}
chrome.runtime.onMessage.addListener((msg,sender,reply)=>{if(msg.type!=="RUN_STEP")return;const s=msg.settings;let result=null;
 if(msg.command==="link")result=clickText(s.link)?"clicked":"not_found";
 if(msg.command==="start")result=clickText(s.startText)?"clicked":"not_found";
 if(msg.command==="continue")result=clickText(s.continueText)?"clicked":"not_found";
 if(msg.command==="next")result=clickText(s.next)?"clicked":"not_found";
 if(msg.command==="target")result=clickText(s.target)?"clicked":"not_found";
 if(msg.command==="availability"){const body=norm(document.body.innerText||"");result=body.includes(norm(s.fullSeats))?"full":"available";}
 if(msg.command==="arrow")result=locateArrow()?"clicked":"not_found";
 reply({result});});
