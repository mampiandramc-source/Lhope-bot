// ==UserScript==
// @name         Lhope Bot
// @namespace    https://github.com/mampiandramc-source/Lhope-bot
// @version      1.0.0
// @description  Automatisation configurable par texte, conditions et boucles via le DOM.
// @match        *://*/*
// @run-at       document-idle
// @grant        none
// ==/UserScript==

(() => {
  'use strict';

  if (window.top !== window.self || document.getElementById('lhope-userscript-host')) return;

  const STORE_KEY = 'lhope-bot-scenario-v1';
  const DEFAULT_SCENARIO = {
    actions: [],
    loopEnabled: false,
    restartTrigger: 'Continuer',
    delayMs: 1200,
    searchTimeoutMs: 10000,
    loopDelayMinMs: 17000,
    loopDelayMaxMs: 25000,
    quotaMin: 16,
    quotaMax: 22
  };

  const clone = value => JSON.parse(JSON.stringify(value));
  const sleep = ms => new Promise(resolve => setTimeout(resolve, ms));
  const normalize = value => String(value ?? '').normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLocaleLowerCase().replace(/\s+/g, ' ').trim();
  const clamp = (value, min, max) => Math.min(max, Math.max(min, Number(value) || min));

  let scenario = loadScenario();
  let running = false;
  let paused = false;
  let stopped = false;
  let currentIndex = 0;
  let loopCount = 0;
  let loopTarget = randomQuota();
  let status = 'Prêt';
  let engineToken = 0;
  let missingSince = 0;
  let pendingVerify = null;
  let shadow;
  let panel;
  let statusNode;
  let counterNode;
  let editor;
  let diagNode;
  let countdownNode;

  function randomQuota() {
    return Math.floor(Math.random() * 7) + 16;
  }

  function loadScenario() {
    try {
      const saved = JSON.parse(localStorage.getItem(STORE_KEY) || 'null');
      return saved && Array.isArray(saved.actions)
        ? { ...clone(DEFAULT_SCENARIO), ...saved }
        : clone(DEFAULT_SCENARIO);
    } catch (_) {
      return clone(DEFAULT_SCENARIO);
    }
  }

  function saveScenario() {
    localStorage.setItem(STORE_KEY, JSON.stringify(scenario, null, 2));
    renderEditor();
    updatePanel();
  }

  function setStatus(message) {
    status = message;
    updatePanel();
  }

  function updatePanel() {
    if (statusNode) statusNode.textContent = status;
    if (counterNode) counterNode.textContent = 'Cycles : ' + loopCount + ' / ' + loopTarget;
    if (countdownNode && !countdownNode.dataset.active) countdownNode.textContent = '';
  }

  function visible(element) {
    if (!(element instanceof Element)) return false;
    const style = getComputedStyle(element);
    const rect = element.getBoundingClientRect();
    return style.display !== 'none' && style.visibility !== 'hidden' &&
      Number(style.opacity) !== 0 && rect.width > 0 && rect.height > 0;
  }

  function nodeText(element) {
    return normalize([
      element.innerText,
      element.textContent,
      element.getAttribute('aria-label'),
      element.getAttribute('title'),
      element.getAttribute('alt')
    ].filter(Boolean).join(' '));
  }

  function findText(wanted) {
    const needle = normalize(wanted);
    if (!needle) return null;
    const candidates = document.querySelectorAll('button,a,[role="button"],[role="link"],input[type="button"],input[type="submit"],label,[tabindex],span,div');
    let best = null;
    let bestScore = Infinity;
    for (const element of candidates) {
      if (!visible(element)) continue;
      const text = nodeText(element);
      if (!text || !text.includes(needle)) continue;
      const rect = element.getBoundingClientRect();
      const score = text.length * 2 + Math.min(1000, rect.width * rect.height / 1000);
      if (score < bestScore) {
        best = element;
        bestScore = score;
      }
    }
    return best;
  }

  function clickableTarget(element) {
    let current = element;
    for (let i = 0; current && i < 8; i++, current = current.parentElement) {
      const role = current.getAttribute('role');
      if (current.matches('button,a,input[type="button"],input[type="submit"],[role="button"],[role="link"]') ||
          current.hasAttribute('onclick') || current.tabIndex >= 0 || role === 'menuitem') return current;
    }
    return element;
  }

  function clickElement(element) {
    if (!element || !visible(element)) return false;
    const target = clickableTarget(element);
    try {
      target.scrollIntoView({ block: 'center', inline: 'center', behavior: 'instant' });
      target.click();
      return true;
    } catch (_) {
      return false;
    }
  }

  function scanPage() {
    const found = [];
    const elements = document.querySelectorAll('body *');
    for (const element of elements) {
      if (!visible(element)) continue;
      const value = (element.innerText || element.getAttribute('aria-label') || '').trim().replace(/\s+/g, ' ');
      if (value && value.length < 180 && !found.includes(value)) found.push(value);
      if (found.length >= 100) break;
    }
    return found;
  }

  function renderDiagnostic() {
    if (!diagNode) return;
    const values = scanPage();
    diagNode.textContent = values.length
      ? values.map((value, index) => (index + 1) + '. ' + value).join('\n')
      : 'Aucun texte visible détecté dans le DOM.';
  }

  function actionSummary(action, index) {
    const type = action.type || 'TEXT';
    return (index + 1) + '. ' + (action.title || 'Action') + ' — ' +
      (type === 'BACK' ? 'Retour navigateur' : type === 'RELOAD' ? 'Actualiser la page' : 'Chercher : ' + (action.findText || '(vide)'));
  }

  function renderEditor() {
    if (!editor) return;
    editor.value = JSON.stringify(scenario, null, 2);
  }

  function parseEditor() {
    try {
      const parsed = JSON.parse(editor.value);
      if (!parsed || !Array.isArray(parsed.actions)) throw new Error('Le champ actions doit être une liste.');
      parsed.actions.forEach((action, index) => {
        if (!action || typeof action !== 'object') throw new Error('Action invalide à la ligne logique ' + (index + 1));
        action.title = String(action.title || 'Action ' + (index + 1));
        action.type = ['TEXT', 'BACK', 'RELOAD'].includes(action.type) ? action.type : 'TEXT';
        action.findText = String(action.findText || '');
        action.clickText = String(action.clickText || '');
        action.verifyText = String(action.verifyText || '');
        action.nextActionNumber = Number(action.nextActionNumber || 0);
        action.conditions = Array.isArray(action.conditions) ? action.conditions : [];
      });
      scenario = { ...clone(DEFAULT_SCENARIO), ...parsed };
      saveScenario();
      setStatus('Scénario enregistré');
    } catch (error) {
      setStatus('JSON invalide : ' + error.message);
    }
  }

  function addAction() {
    const title = prompt('Nom de cette action :', 'Nouvelle action');
    if (title === null) return;
    const typeInput = prompt('Type : TEXT, BACK ou RELOAD', 'TEXT');
    if (typeInput === null) return;
    const type = typeInput.trim().toUpperCase();
    if (!['TEXT', 'BACK', 'RELOAD'].includes(type)) {
      setStatus('Type inconnu. Utilise TEXT, BACK ou RELOAD.');
      return;
    }
    const findText = type === 'TEXT' ? (prompt('Texte à rechercher :', '') ?? null) : '';
    if (findText === null) return;
    const clickText = type === 'TEXT' ? (prompt('Texte à cliquer (vide = élément trouvé) :', '') ?? '') : '';
    scenario.actions.push({
      title, type, findText, clickText, verifyText: '',
      nextActionNumber: 0, countsTowardQuota: false, conditions: []
    });
    saveScenario();
    setStatus('Action ajoutée. Tu peux modifier tous les détails dans le JSON.');
  }

  function addCondition() {
    const index = Number(prompt('Numéro de l’action à laquelle ajouter une condition :', '1')) - 1;
    if (!Number.isInteger(index) || !scenario.actions[index]) return;
    const whenText = prompt('SI ce texte apparaît :', '');
    if (whenText === null || !whenText.trim()) return;
    const clickText = prompt('ALORS cliquer sur (vide = texte de condition) :', '') ?? '';
    const nextActionNumber = Number(prompt('Action suivante (0 = suivante, -1 = relancer) :', '0') || 0);
    scenario.actions[index].conditions.push({ whenText, clickText, nextActionNumber });
    saveScenario();
    setStatus('Condition ajoutée');
  }

  async function countdown(ms, token) {
    const end = Date.now() + ms;
    if (countdownNode) countdownNode.dataset.active = '1';
    while (Date.now() < end && token === engineToken && running && !paused) {
      const seconds = Math.ceil((end - Date.now()) / 1000);
      if (countdownNode) countdownNode.textContent = 'Reprise dans ' + seconds + ' s';
      await sleep(250);
    }
    if (countdownNode) {
      countdownNode.textContent = '';
      delete countdownNode.dataset.active;
    }
  }

  async function waitForText(text, timeout, token) {
    const deadline = Date.now() + timeout;
    while (Date.now() < deadline && token === engineToken && running && !paused) {
      const found = findText(text);
      if (found) return found;
      await sleep(350);
    }
    return null;
  }

  async function performAction(action, token) {
    if (action.type === 'BACK') {
      if (history.length > 1) {
        history.back();
        setStatus('Retour navigateur demandé');
        return true;
      }
      setStatus('Aucune page précédente dans cet onglet');
      return false;
    }
    if (action.type === 'RELOAD') {
      setStatus('Actualisation de la page…');
      location.reload();
      return true;
    }

    const primary = findText(action.findText);
    if (primary) {
      const target = action.clickText ? findText(action.clickText) : primary;
      if (!target || !clickElement(target)) {
        setStatus('Élément trouvé mais clic impossible : ' + action.findText);
        return false;
      }
      if (action.verifyText) {
        setStatus('Clic effectué • vérification : ' + action.verifyText);
        const verified = await waitForText(action.verifyText, scenario.searchTimeoutMs, token);
        if (!verified) {
          setStatus('Vérification non trouvée : ' + action.verifyText);
          return false;
        }
      }
      return true;
    }

    for (const condition of action.conditions || []) {
      const conditionNode = findText(condition.whenText);
      if (!conditionNode) continue;
      const target = condition.clickText ? findText(condition.clickText) : conditionNode;
      if (!target || !clickElement(target)) {
        setStatus('Condition trouvée mais clic impossible : ' + condition.whenText);
        return false;
      }
      if (Number(condition.nextActionNumber) === -1 && scenario.loopEnabled) {
        currentIndex = 0;
        setStatus('Condition détectée • relance immédiate');
      } else if (Number(condition.nextActionNumber) > 0) {
        currentIndex = Number(condition.nextActionNumber) - 1;
      }
      return true;
    }

    return false;
  }

  async function runEngine(token) {
    while (running && !paused && token === engineToken) {
      if (!scenario.actions.length) {
        setStatus('Ajoute au moins une action dans le scénario');
        pauseBot();
        return;
      }

      if (scenario.loopEnabled && scenario.restartTrigger && currentIndex >= scenario.actions.length) {
        setStatus('Séquence terminée • attente de « ' + scenario.restartTrigger + ' »');
        const trigger = await waitForText(scenario.restartTrigger, 24 * 60 * 60 * 1000, token);
        if (!trigger || token !== engineToken) return;
        loopCount++;
        updatePanel();
        if (loopCount >= loopTarget) {
          pauseBot('Quota de cycles atteint');
          return;
        }
        currentIndex = 0;
        const min = clamp(scenario.loopDelayMinMs, 0, 300000);
        const max = clamp(scenario.loopDelayMaxMs, min, 300000);
        const delay = Math.floor(min + Math.random() * (max - min + 1));
        setStatus('Déclencheur détecté • délai avant reprise');
        await countdown(delay, token);
        continue;
      }

      if (currentIndex >= scenario.actions.length) {
        if (scenario.loopEnabled) {
          loopCount++;
          updatePanel();
          if (loopCount >= loopTarget) {
            pauseBot('Quota de cycles atteint');
            return;
          }
          currentIndex = 0;
          const min = clamp(scenario.loopDelayMinMs, 0, 300000);
          const max = clamp(scenario.loopDelayMaxMs, min, 300000);
          await countdown(Math.floor(min + Math.random() * (max - min + 1)), token);
          continue;
        }
        running = false;
        setStatus('Séquence terminée');
        return;
      }

      const action = scenario.actions[currentIndex];
      setStatus('Action ' + (currentIndex + 1) + '/' + scenario.actions.length + ' • ' + (action.title || 'Sans nom'));
      const success = await performAction(action, token);
      if (token !== engineToken || !running || paused) return;

      if (success) {
        missingSince = 0;
        if (currentIndex < scenario.actions.length && scenario.actions[currentIndex] === action) {
          currentIndex = Number(action.nextActionNumber) > 0
            ? Number(action.nextActionNumber) - 1
            : currentIndex + 1;
        }
        await sleep(clamp(scenario.delayMs, 200, 30000));
      } else {
        if (!missingSince) missingSince = Date.now();
        const elapsed = Date.now() - missingSince;
        if (elapsed >= clamp(scenario.searchTimeoutMs, 1000, 120000)) {
          pauseBot('Pause sécurité • texte principal et conditions introuvables');
          return;
        }
        setStatus('Recherche… ' + (action.findText || 'conditions') + ' • ' +
          Math.ceil((scenario.searchTimeoutMs - elapsed) / 1000) + ' s');
        await sleep(500);
      }
    }
  }

  function startBot() {
    if (running && paused) {
      paused = false;
      const token = ++engineToken;
      setStatus('Reprise…');
      runEngine(token);
      return;
    }
    if (running) return;
    if (!scenario.actions.length) {
      setStatus('Ajoute au moins une action');
      return;
    }
    running = true;
    paused = false;
    stopped = false;
    missingSince = 0;
    const token = ++engineToken;
    setStatus('Bot démarré');
    runEngine(token);
  }

  function pauseBot(message = 'Pause manuelle') {
    if (!running) return;
    paused = true;
    engineToken++;
    setStatus(message);
  }

  function stopBot() {
    running = false;
    paused = false;
    stopped = true;
    engineToken++;
    currentIndex = 0;
    pendingVerify = null;
    setStatus('Bot arrêté');
  }

  function restartBot() {
    engineToken++;
    running = false;
    paused = false;
    currentIndex = 0;
    missingSince = 0;
    loopCount = 0;
    loopTarget = randomQuota();
    setStatus('Scénario réinitialisé');
    startBot();
  }

  function buildPanel() {
    const host = document.createElement('div');
    host.id = 'lhope-userscript-host';
    host.style.cssText = 'all:initial;position:fixed;z-index:2147483647;top:90px;right:10px;pointer-events:none;';
    document.documentElement.appendChild(host);
    shadow = host.attachShadow({ mode: 'open' });
    shadow.innerHTML = `
      <style>
        *{box-sizing:border-box;font-family:Arial,sans-serif}
        #panel{pointer-events:auto;width:min(340px,calc(100vw - 20px));max-height:78vh;overflow:auto;background:#0f1624;color:#edf2ff;border:1px solid #40516e;border-radius:13px;box-shadow:0 8px 30px #0009;padding:9px;font-size:12px}
        #head{display:flex;align-items:center;gap:8px;cursor:move;font-weight:700;color:#cbd8f2;padding:4px}
        #head span{flex:1}
        button{border:1px solid #526684;background:#263750;color:white;border-radius:8px;padding:8px 9px;font-size:12px;cursor:pointer}
        button:active{background:#405a7c}
        .row{display:flex;gap:5px;margin:6px 0}.row button{flex:1}
        #status{color:#c3d0e6;min-height:30px;padding:6px 3px;overflow-wrap:anywhere}
        #counter{color:#ffd27e;font-weight:bold;padding:3px}
        #countdown{color:#9fd9ff;padding:3px}
        textarea{width:100%;min-height:170px;resize:vertical;background:#172235;color:#e8efff;border:1px solid #40516e;border-radius:8px;padding:8px;font:11px/1.4 monospace}
        #diag{white-space:pre-wrap;max-height:140px;overflow:auto;background:#172235;padding:7px;border-radius:7px;color:#cbd8f2;font-size:10px}
        .hint{color:#9baac4;font-size:10px;line-height:1.4}
        details{margin-top:8px} summary{cursor:pointer;color:#bcd0f4;padding:5px}
      </style>
      <section id="panel">
        <div id="head"><span>LHOPE BOT • DÉPLACER</span><button id="hide" title="Masquer">—</button><button id="close" title="Fermer le panneau">×</button></div>
        <div id="status">Prêt</div><div id="counter">Cycles : 0 / ${loopTarget}</div><div id="countdown"></div>
        <div class="row"><button id="start">▶ Démarrer</button><button id="pause">Ⅱ Pause</button><button id="stop">■ Arrêter</button></div>
        <div class="row"><button id="restart">↻ Recommencer</button><button id="scan">Diag</button><button id="sync">⟳ Sync</button></div>
        <details open><summary>Scénario et actions</summary>
          <div class="row"><button id="add">+ Action</button><button id="condition">+ Condition</button></div>
          <textarea id="editor" spellcheck="false" aria-label="Scénario JSON"></textarea>
          <div class="row"><button id="save">Enregistrer JSON</button><button id="export">Exporter</button><button id="import">Importer</button></div>
          <div class="hint">Types : TEXT (chercher et cliquer), BACK (historique du navigateur), RELOAD (actualiser). Conditions : {"whenText":"texte","clickText":"","nextActionNumber":0}. 0 = action suivante, -1 = relance immédiate si la boucle est active.</div>
        </details>
        <details><summary>Diagnostic DOM</summary><div class="row"><button id="scanAgain">Analyser la page</button></div><div id="diag">Appuie sur Diag pour lire les textes visibles.</div></details>
      </section>`;
    panel = shadow.querySelector('#panel');
    statusNode = shadow.querySelector('#status');
    counterNode = shadow.querySelector('#counter');
    countdownNode = shadow.querySelector('#countdown');
    editor = shadow.querySelector('#editor');
    diagNode = shadow.querySelector('#diag');

    const on = (id, fn) => shadow.querySelector('#' + id).addEventListener('click', fn);
    on('start', startBot);
    on('pause', () => pauseBot());
    on('stop', stopBot);
    on('restart', restartBot);
    on('scan', () => { renderDiagnostic(); shadow.querySelector('details:last-child').open = true; });
    on('scanAgain', renderDiagnostic);
    on('sync', () => { missingSince = 0; setStatus('Page synchronisée • ' + document.querySelectorAll('body *').length + ' éléments DOM'); });
    on('add', addAction);
    on('condition', addCondition);
    on('save', parseEditor);
    on('export', exportScenario);
    on('import', importScenario);
    on('hide', () => { panel.style.display = 'none'; showBubble(); });
    on('close', () => { panel.style.display = 'none'; showBubble(); });
    renderEditor();
    updatePanel();
    makeDraggable(shadow.querySelector('#head'), host);
  }

  function showBubble() {
    if (shadow.querySelector('#bubble')) return;
    const bubble = document.createElement('button');
    bubble.id = 'bubble';
    bubble.textContent = 'LH';
    bubble.style.cssText = 'pointer-events:auto;position:fixed;right:10px;top:90px;width:45px;height:45px;border-radius:50%;background:#233b5d;color:white;border:1px solid #6a83a9;font-weight:bold;';
    shadow.appendChild(bubble);
    bubble.addEventListener('click', () => {
      bubble.remove();
      panel.style.display = '';
    });
  }

  function makeDraggable(handle, host) {
    let startX = 0, startY = 0, originX = 0, originY = 0, dragging = false;
    handle.addEventListener('pointerdown', event => {
      if (event.target.closest('button')) return;
      dragging = true;
      startX = event.clientX; startY = event.clientY;
      const rect = host.getBoundingClientRect();
      originX = rect.left; originY = rect.top;
      handle.setPointerCapture(event.pointerId);
    });
    handle.addEventListener('pointermove', event => {
      if (!dragging) return;
      host.style.left = Math.max(0, originX + event.clientX - startX) + 'px';
      host.style.top = Math.max(0, originY + event.clientY - startY) + 'px';
      host.style.right = 'auto';
    });
    handle.addEventListener('pointerup', () => { dragging = false; });
    handle.addEventListener('pointercancel', () => { dragging = false; });
  }

  function exportScenario() {
    const blob = new Blob([JSON.stringify(scenario, null, 2)], { type: 'application/json' });
    const url = URL.createObjectURL(blob);
    const anchor = document.createElement('a');
    anchor.href = url;
    anchor.download = 'lhope-bot-scenario.json';
    anchor.click();
    URL.revokeObjectURL(url);
    setStatus('Export JSON lancé');
  }

  function importScenario() {
    const input = document.createElement('input');
    input.type = 'file';
    input.accept = 'application/json,.json';
    input.addEventListener('change', async () => {
      const file = input.files && input.files[0];
      if (!file) return;
      try {
        const parsed = JSON.parse(await file.text());
        if (!parsed || !Array.isArray(parsed.actions)) throw new Error('Format de scénario invalide');
        scenario = { ...clone(DEFAULT_SCENARIO), ...parsed };
        saveScenario();
        setStatus('Scénario importé');
      } catch (error) {
        setStatus('Import impossible : ' + error.message);
      }
    });
    input.click();
  }

  buildPanel();
  console.info('[Lhope Bot] Userscript chargé. Les scénarios sont stockés localement pour ce site.');
})();
