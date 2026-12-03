const defaults={url:"https://pr.social/tasks",link:"Lien sur instagram",startText:"Commencer",target:"Zeze",fullSeats:"Toutes les places sont prises",continueText:"Continuer",next:"Tâche suivante",goal:20,successes:0,running:false,step:"Prêt à démarrer"};
let timer=null, busy=false, tabId=null, state={...defaults};
async function load(){state={...defaults,...await chrome.storage.local.get(defaults)};}
async function save(p){Object.assign(state,p);await chrome.storage.local.set(p);}
async function say(step){await save({step});}
async function inject(command){if(tabId==null)return null;try{const r=await chrome.tabs.sendMessage(tabId,{type:"RUN_STEP",command,settings:state});return r?.result??null;}catch(e){return null;}}
async function tick(){
 if(!state.running||busy)return;busy=true;
 try{
  const tab=await chrome.tabs.get(tabId).catch(()=>null);if(!tab){await pause("Onglet introuvable");return;}
  const url=tab.url||"";
  if(url.includes("instagram.com")){
    if(state.phase!=="instagram"){state.phase="instagram";await say("Instagram ouvert — recherche de "+state.target);}
    const r=await inject("target");
    if(r==="clicked"){await save({phase:"returning",verifiedPending:true});await say("Cible cliquée — retour à la tâche");await chrome.tabs.goBack(tabId);}
    else if(r==="not_found")await say("Recherche de "+state.target+"…");
    return;
  }
  if(!url.includes("pr.social")){await say("Ouvre la page des tâches pr.social");return;}
  if(state.phase==="returning"||state.phase==="instagram_done"){
    const r=await inject("continue");
    if(r==="clicked"){await save({phase:"next"});await say("Continuer — recherche de Tâche suivante");return;}
    await say("Recherche de "+state.continueText);return;
  }
  if(state.phase==="next"){
    const r=await inject("next");
    if(r==="clicked"){const n=state.successes+(state.verifiedPending?1:0);await save({successes:n,verifiedPending:false,phase:"link"});if(n>=state.goal){await pause("Objectif atteint");return;}await say("Tâche suivante — nouvelle boucle");return;}
    await say("Recherche de "+state.next);return;
  }
  if(state.phase==="start"){
    const r=await inject("start");
    if(r==="clicked"){await save({phase:"availability"});await say("Commencer cliqué — vérification des places");return;}
    await say("Recherche de "+state.startText);return;
  }
  if(state.phase==="availability"){
    const r=await inject("availability");
    if(r==="full"){await save({phase:"next",verifiedPending:false});await say("Places prises — passage à la tâche suivante");return;}
    if(r==="available"){await save({phase:"arrow"});await say("Places disponibles — repérage de ↗");return;}
    await say("Vérification des places");return;
  }
  if(state.phase==="arrow"){
    const r=await inject("arrow");
    if(r==="clicked"){await save({phase:"wait_instagram"});await say("Flèche ↗ cliquée — attente Instagram");return;}
    await say("Recherche du bouton ↗ entre les deux textes");return;
  }
  if(state.phase==="wait_instagram"){await say("Attente de l'ouverture Instagram");return;}
  const r=await inject("link");
  if(r==="clicked"){await save({phase:"start"});await say("Lien Instagram trouvé — recherche de Commencer");return;}
  await say("Recherche de "+state.link);
 }finally{busy=false;}
}
async function start(){await load();const [tab]=await chrome.tabs.query({active:true,lastFocusedWindow:true});if(!tab?.id)throw Error("Aucun onglet actif");tabId=tab.id;if(!tab.url?.includes("pr.social")){await chrome.tabs.update(tabId,{url:state.url});}await save({running:true,phase:"link",step:"Démarrage"});if(timer)clearInterval(timer);timer=setInterval(tick,1400);tick();}
async function pause(message="En pause"){if(timer)clearInterval(timer);timer=null;await save({running:false,step:message});}
chrome.runtime.onMessage.addListener((msg,sender,reply)=>{(async()=>{if(msg.type==="START")await start();if(msg.type==="PAUSE")await pause();reply({ok:true});})().catch(e=>reply({ok:false,error:String(e)}));return true;});
chrome.tabs.onUpdated.addListener(async(id,info,tab)=>{if(id===tabId&&info.status==="complete"&&state.running){if((tab.url||"").includes("instagram.com")&&state.phase==="wait_instagram"){await save({phase:"instagram"});await say("Instagram ouvert — recherche de "+state.target);}else if((tab.url||"").includes("pr.social")&&state.phase==="returning"){await save({phase:"instagram_done"});}}});
chrome.runtime.onStartup.addListener(load);load();