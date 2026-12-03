const $=id=>document.getElementById(id);
const defaults={url:"https://pr.social/tasks",link:"Lien sur instagram",startText:"Commencer",target:"Zeze",fullSeats:"Toutes les places sont prises",continueText:"Continuer",next:"Tâche suivante",goal:20,successes:0,running:false,step:"Prêt à démarrer"};
async function init(){const s=await chrome.storage.local.get(defaults);for(const k of ["url","link","startText","target","fullSeats","continueText","next","goal"])$(k).value=s[k];$("count").textContent=s.successes+" / "+s.goal;$("progress").style.width=Math.min(100,s.successes/s.goal*100)+"%";$("status").textContent=s.running?"ACTIF":"EN PAUSE";$("step").textContent=s.step||"Prêt à démarrer";}
$("save").onclick=async()=>{const v={};for(const k of ["url","link","startText","target","fullSeats","continueText","next"])v[k]=$(k).value.trim();v.goal=Math.max(1,Number($("goal").value)||20);await chrome.storage.local.set(v);$("step").textContent="Réglages enregistrés";};
$("start").onclick=async()=>{await chrome.runtime.sendMessage({type:"START"});init();};
$("pause").onclick=async()=>{await chrome.runtime.sendMessage({type:"PAUSE"});init();};
chrome.storage.onChanged.addListener(init);init();