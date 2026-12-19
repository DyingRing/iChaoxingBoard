import * as cheerio from 'cheerio';

/**
 * 学习通视频页公共运行时：选择器、反爬检测、互动弹题提取和注入脚本。
 * 仅包含页面事实与 DOM 辅助；不在这里直接提交答案，避免和服务端状态机耦合。
 */

export const VIDEO_QUIZ_SELECTORS = [
  '.ans-videoquiz', '.videoquiz', '.ans-videosquiz',
  '[class*="videoquiz"]', '[id*="videoquiz"]',
] as const;

export const VIDEO_QUIZ_OPTION_SELECTORS = [
  '.ans-videoquiz-opt', '.ans-videosquiz-opt',
  '.ans-videoquiz-opts li', '.videoquiz-opt',
  '.topic-answer li', '.answerList li', '.answer-list li',
  '.singleQuestion li', '.marking_wrap li',
] as const;

export const VIDEO_QUIZ_SUBMIT_SELECTORS = [
  '#videoquiz-submit', '.ans-videoquiz-submit', '.ans-videosquiz-submit',
  '.videoquiz-submit', '.submitBtn', '.tijiao',
] as const;

export const VIDEO_QUIZ_CONTINUE_SELECTORS = [
  '#videoquiz-continue', '.ans-videoquiz-continue', '.videoquiz-continue',
] as const;

export const VIDEO_ANNOTATION_CONTINUE_SELECTORS = [
  '.ans-videoannotation .continueLearn', '.videoannotation .continueLearn',
  '.continueLearn', '[class*="videoannotation"] .continueLearn',
] as const;

export const ANTI_SPIDER_URL_PATTERN = /antispiderShowVerify|processVerify|verifyCode|captcha|\/verify\b/i;

export interface VideoQuiz {
  stem: string;
  options: string[];
  multiple: boolean;
  quizId?: string;
  source?: 'frame' | 'top';
}

export interface VideoAntispiderState {
  blocked: boolean;
  reason?: string;
}

export interface VideoPageState {
  quiz: VideoQuiz | null;
  annotation: boolean;
  antispider: VideoAntispiderState;
  contextId?: number;
}

/** 判断页面是否已经落到验证码、反爬或人脸核验页；只返回人工阻断信息，不自动绕过。 */
export function detectAntispiderPage(url: string, bodyText: string): VideoAntispiderState {
  const href = String(url || '');
  const text = String(bodyText || '').replace(/\s+/g, ' ');
  if (ANTI_SPIDER_URL_PATTERN.test(href)) {
    return { blocked: true, reason: `页面跳转到验证/反爬地址：${href.slice(0, 120)}` };
  }
  if (/(操作异常|检测到异常|访问过于频繁)/.test(text) && /(验证码|安全验证|滑块|请完成验证)/.test(text)) {
    return { blocked: true, reason: '页面出现操作异常与验证码提示，需要人工完成验证' };
  }
  if (/chapterVideoFaceQrMaskDiv/.test(text) || /人脸(核验|验证|识别)/.test(text) && /二维码|扫码/.test(text)) {
    return { blocked: true, reason: '页面出现人脸核验/扫码验证，需要人工处理' };
  }
  return { blocked: false };
}

function cleanNodeText($: cheerio.CheerioAPI, el: cheerio.Cheerio<any>): string {
  return String(el.text() || '').replace(/\s+/g, ' ').trim();
}

/** 从页面 HTML/fixture 提取视频中途弹题；只做结构提取，不猜答案。 */
export function extractVideoQuizFromHtml(html: string): VideoQuiz | null {
  const $ = cheerio.load(html);
  let root: cheerio.Cheerio<any> | null = null;
  for (const selector of VIDEO_QUIZ_SELECTORS) {
    const found = $(selector).filter((_, el) => {
      const node = $(el);
      return cleanNodeText($, node).length > 0 && node.find('input,li,button,a,[role="radio"],[role="checkbox"]').length > 0;
    });
    if (found.length) { root = found.first(); break; }
  }
  if (!root) return null;
  let optEls: cheerio.Cheerio<any> = $();
  for (const selector of VIDEO_QUIZ_OPTION_SELECTORS) {
    const found = root.find(selector);
    if (found.length) { optEls = found; break; }
  }
  if (!optEls.length) optEls = root.find('input[type="radio"], input[type="checkbox"]').parent();
  const options = optEls
    .map((_, el) => cleanNodeText($, $(el)))
    .get()
    .filter((v: string) => v && v.length <= 300)
    .filter((v: string, i: number, arr: string[]) => arr.indexOf(v) === i)
    .slice(0, 12);
  if (options.length < 1) return null;
  const titleEl = root.find('.ans-videoquiz-title, .videoquiz-title, .ans-videoquiz-topic, .topic-title, .title').first();
  const stem = cleanNodeText($, titleEl.length ? titleEl : root)
    .replace(/\s+/g, ' ')
    .slice(0, 1000);
  const multiple = root.find('input[type="checkbox"]').length > 0 || root.find('.ans-videoquiz-opt.multi, [class*="multiple"]').length > 0;
  const quizId = root.attr('data-quizid') || root.attr('data-questionid') || root.attr('data') || undefined;
  return { stem, options, multiple, ...(quizId ? { quizId } : {}) };
}

/** 递归检查任务原始数据是否带视频互动题/时间轴标记，用于提前绕过 direct 快路径。 */
export function hasInteractiveVideoMetadata(value: unknown, depth = 0): boolean {
  if (value == null || depth > 5) return false;
  if (typeof value === 'string') {
    return /validationUrl2|initdatawithviewerV2|quizDatas|annotationDatas|videoquiz|validateUrl/i.test(value);
  }
  if (typeof value !== 'object') return false;
  if (Array.isArray(value)) return value.some((item) => hasInteractiveVideoMetadata(item, depth + 1));
  const record = value as Record<string, unknown>;
  for (const [key, child] of Object.entries(record)) {
    if (/validationUrl2|initdatawithviewerV2|quizDatas|annotationDatas|videoquiz/i.test(key)) return true;
    if (hasInteractiveVideoMetadata(child, depth + 1)) return true;
  }
  return false;
}

/** 在页面/iframe 上下文执行的表达式；返回 JSON 字符串，Chrome CDP 可直接 returnByValue。 */
export const VIDEO_PAGE_STATE_EXPRESSION = `(() => {
  const visible = (el) => {
    try {
      const r = el.getBoundingClientRect();
      const s = getComputedStyle(el);
      return r.width > 1 && r.height > 1 && s.display !== 'none' && s.visibility !== 'hidden' && Number(s.opacity) !== 0;
    } catch (e) { return false; }
  };
  const txt = (el) => String(el && (el.innerText || el.textContent) || '').replace(/\\s+/g, ' ').trim();
  const docs = [];
  const seen = [];
  const collect = (root, depth) => {
    if (!root || depth > 3) return;
    let d = null;
    try { d = root.document || root; } catch (e) { return; }
    if (!d || seen.indexOf(d) >= 0) return;
    seen.push(d); docs.push(d);
    let frames = [];
    try { frames = [...d.querySelectorAll('iframe,frame')]; } catch (e) {}
    for (const f of frames) { try { if (f.contentWindow) collect(f.contentWindow, depth + 1); } catch (e) {} }
  };
  collect(window, 0);
  try { if (window.top && window.top !== window) collect(window.top, 0); } catch (e) {}
  const findVisible = (selectors) => {
    for (const sel of selectors) {
      for (const doc of docs) {
        let list = [];
        try { list = [...doc.querySelectorAll(sel)]; } catch (e) {}
        const hit = list.find(visible);
        if (hit) return hit;
      }
    }
    return null;
  };
  const quizSelectors = ${JSON.stringify(VIDEO_QUIZ_SELECTORS)};
  const optionSelectors = ${JSON.stringify(VIDEO_QUIZ_OPTION_SELECTORS)};
  let quiz = null;
  for (const doc of docs) {
    for (const sel of quizSelectors) {
      let list = [];
      try { list = [...doc.querySelectorAll(sel)]; } catch (e) {}
      for (const el of list) {
        if (!visible(el)) continue;
        const opts = [];
        for (const os of optionSelectors) {
          let found = [];
          try { found = [...el.querySelectorAll(os)]; } catch (e) {}
          for (const o of found) if (visible(o) && txt(o)) opts.push(txt(o));
          if (opts.length) break;
        }
        if (!opts.length) {
          for (const inp of el.querySelectorAll('input[type=radio],input[type=checkbox]')) {
            if (!visible(inp)) continue;
            const label = inp.closest('label') || inp.parentElement;
            if (label && txt(label)) opts.push(txt(label));
          }
        }
        if (!opts.length) continue;
        const title = el.querySelector('.ans-videoquiz-title,.videoquiz-title,.ans-videoquiz-topic,.topic-title,.title');
        quiz = {
          stem: txt(title || el).slice(0, 1000),
          options: [...new Set(opts)].slice(0, 12),
          multiple: el.querySelectorAll('input[type=checkbox]').length > 0 || !!el.querySelector('[class*="multiple"]'),
          ...(el.getAttribute('data-quizid') || el.getAttribute('data-questionid') ? { quizId: el.getAttribute('data-quizid') || el.getAttribute('data-questionid') } : {}),
        };
        break;
      }
      if (quiz) break;
    }
    if (quiz) break;
  }
  const annotation = !!findVisible(${JSON.stringify(VIDEO_ANNOTATION_CONTINUE_SELECTORS)});
  let antispiderUrl = false;
  let antispiderText = false;
  let faceVerify = false;
  let badUrl = '';
  for (const doc of docs) {
    try {
      const win = doc.defaultView || window;
      const href = String(win.location.href || '');
      const body = String(doc.body ? doc.body.innerText || '' : '');
      if (${ANTI_SPIDER_URL_PATTERN}.test(href)) { antispiderUrl = true; badUrl = href; }
      if (/(操作异常|检测到异常|访问过于频繁)/.test(body) && /(验证码|安全验证|滑块|请完成验证)/.test(body)) antispiderText = true;
      if (/chapterVideoFaceQrMaskDiv/.test(body) || (/(人脸核验|人脸验证|人脸识别)/.test(body) && /(二维码|扫码)/.test(body))) faceVerify = true;
    } catch (e) {}
  }
  const antispider = antispiderUrl || antispiderText || faceVerify
    ? { blocked: true, reason: antispiderUrl ? '页面跳转到验证/反爬地址：' + badUrl.slice(0, 120) : antispiderText ? '页面出现操作异常与验证码提示，需要人工完成验证' : '页面出现人脸核验/扫码验证，需要人工处理' }
    : { blocked: false };
  return JSON.stringify({ quiz, annotation, antispider });
})()`;

/** 构造把字母/真假答案点击到视频弹题并提交的页面表达式。 */
export function buildVideoQuizApplyExpression(answer: string): string {
  return `(() => {
    const ANSWER = ${JSON.stringify(String(answer || ''))};
    const optionSelectors = ${JSON.stringify(VIDEO_QUIZ_OPTION_SELECTORS)};
    const submitSelectors = ${JSON.stringify(VIDEO_QUIZ_SUBMIT_SELECTORS)};
    const visible = (el) => { try { const r = el.getBoundingClientRect(); const s = getComputedStyle(el); return r.width > 1 && r.height > 1 && s.display !== 'none' && s.visibility !== 'hidden'; } catch (e) { return false; } };
    const txt = (el) => String(el && (el.innerText || el.textContent) || '').replace(/\\s+/g, ' ').trim();
    const docs = [];
    const seen = [];
    const collect = (root, depth) => {
      if (!root || depth > 3) return;
      let d = null;
      try { d = root.document || root; } catch (e) { return; }
      if (!d || seen.indexOf(d) >= 0) return;
      seen.push(d); docs.push(d);
      let frames = [];
      try { frames = [...d.querySelectorAll('iframe,frame')]; } catch (e) {}
      for (const f of frames) { try { if (f.contentWindow) collect(f.contentWindow, depth + 1); } catch (e) {} }
    };
    collect(window, 0);
    try { if (window.top && window.top !== window) collect(window.top, 0); } catch (e) {}
    const quizSelectors = ${JSON.stringify(VIDEO_QUIZ_SELECTORS)};
    let root = null;
    for (const doc of docs) {
      for (const sel of quizSelectors) {
        try { root = [...doc.querySelectorAll(sel)].find(visible) || root; } catch (e) {}
        if (root) break;
      }
      if (root) break;
    }
    if (!root) return JSON.stringify({ ok: false, message: '弹题容器不存在' });
    let opts = [];
    for (const sel of optionSelectors) {
      try { opts = [...root.querySelectorAll(sel)].filter(visible); } catch (e) {}
      if (opts.length) break;
    }
    if (!opts.length) { try { opts = [...root.querySelectorAll('label')].filter(visible); } catch (e) {} }
    const letters = [...new Set(ANSWER.toUpperCase().match(/[A-Z]/g) || [])];
    const isJudgement = ANSWER === 'true' || ANSWER === 'false';
    const picked = [];
    if (isJudgement) {
      const want = ANSWER === 'true' ? /对|正确|是|√|true/i : /错|错误|否|×|false/i;
      const hit = opts.find((o) => want.test(txt(o)));
      if (hit) { (hit.querySelector('input') || hit).click(); picked.push(txt(hit)); }
    } else {
      for (const letter of letters) {
        const idx = letter.charCodeAt(0) - 65;
        const el = opts[idx];
        if (!el) continue;
        const input = el.querySelector('input[type=radio],input[type=checkbox]');
        if (input) { input.click(); if (!input.checked) { input.checked = true; input.dispatchEvent(new Event('change', { bubbles: true })); } }
        else el.click();
        picked.push(txt(el));
      }
    }
    if (!picked.length) return JSON.stringify({ ok: false, message: '未能匹配弹题选项（答案 ' + ANSWER + '）', optionCount: opts.length });
    let submit = null;
    const qdoc = root.ownerDocument || document;
    for (const sel of submitSelectors) { try { submit = qdoc.querySelector(sel); } catch (e) {} if (submit && visible(submit)) break; }
    if (submit) { try { submit.click(); } catch (e) {} }
    return JSON.stringify({ ok: true, picked, submitted: !!submit, optionCount: opts.length });
  })()`;
}

/** 点击视频弹题/批注的继续按钮。 */
export const VIDEO_QUIZ_CONTINUE_EXPRESSION = `(() => {
  const sels = ${JSON.stringify([...VIDEO_QUIZ_CONTINUE_SELECTORS, ...VIDEO_ANNOTATION_CONTINUE_SELECTORS])};
  const visible = (el) => { try { const r = el.getBoundingClientRect(); const s = getComputedStyle(el); return r.width > 1 && r.height > 1 && s.display !== 'none' && s.visibility !== 'hidden'; } catch (e) { return false; } };
  const docs = [document];
  try { for (const f of document.querySelectorAll('iframe,frame')) { try { if (f.contentDocument) docs.push(f.contentDocument); } catch (e) {} } } catch (e) {}
  for (const sel of sels) {
    for (const doc of docs) {
      let list = [];
      try { list = [...doc.querySelectorAll(sel)]; } catch (e) {}
      const hit = list.find(visible);
      if (hit) { try { hit.click(); } catch (e) {} return JSON.stringify({ clicked: true, selector: sel }); }
    }
  }
  return JSON.stringify({ clicked: false });
})()`;

/**
 * 注入到每个新文档的播放保护脚本：真实后台检测 + 阻止失焦暂停 + 反爬/弹题时让出。
 * 依据公开页面行为自行实现，不包含自动答题逻辑。
 */
export const VIDEO_PLAYBACK_SHIELD_SCRIPT = `(() => {
  if (window.__studyPlaybackShield) return;
  window.__studyPlaybackShield = true;
  try {
    const realHidden = Object.getOwnPropertyDescriptor(Document.prototype, 'hidden');
    const realState = Object.getOwnPropertyDescriptor(Document.prototype, 'visibilityState');
    const realHasFocus = Document.prototype.hasFocus;
    const reallyBackground = () => {
      try {
        const hidden = realState && realState.get ? realState.get.call(document) !== 'visible' : (realHidden && realHidden.get ? realHidden.get.call(document) : false);
        return hidden || !realHasFocus.call(document);
      } catch (e) { return false; }
    };
    const quizSelector = '.ans-videoquiz, .videoquiz, [class*="videoquiz"], .ans-videoannotation, .ans-videoannotation .continueLearn';
    for (const prop of ['hidden', 'webkitHidden']) { try { Object.defineProperty(Document.prototype, prop, { configurable: true, get: () => false }); } catch (e) {} }
    for (const prop of ['visibilityState', 'webkitVisibilityState']) { try { Object.defineProperty(Document.prototype, prop, { configurable: true, get: () => 'visible' }); } catch (e) {} }
    try { Document.prototype.hasFocus = () => true; } catch (e) {}
    const blocked = new Set(['blur', 'visibilitychange', 'webkitvisibilitychange', 'pagehide', 'freeze']);
    for (const type of blocked) {
      window.addEventListener(type, (e) => { if (reallyBackground() && !document.querySelector(quizSelector)) e.stopImmediatePropagation(); }, true);
      document.addEventListener(type, (e) => { if (reallyBackground() && !document.querySelector(quizSelector)) e.stopImmediatePropagation(); }, true);
    }
    const origPause = HTMLMediaElement.prototype.pause;
    HTMLMediaElement.prototype.pause = function () {
      try {
        const nearEnd = Number.isFinite(this.duration) && this.currentTime >= this.duration - 0.6;
        if (!this.ended && !nearEnd && reallyBackground() && !document.querySelector(quizSelector)) return;
      } catch (e) {}
      return origPause.apply(this, arguments);
    };
  } catch (e) {}
})();`;

export const VIDEO_TOP_BUS_SCRIPT = `(() => {
  if (window.top !== window || window.__studyVideoBus) return;
  window.__studyVideoBus = { frames: {}, updatedAt: 0 };
  window.addEventListener('message', (ev) => {
    const d = ev && ev.data;
    if (!d || d.__studyVideoEvent !== true) return;
    window.__studyVideoBus.frames[String(d.frameId || '')] = { ...d, at: Date.now() };
    window.__studyVideoBus.updatedAt = Date.now();
  });
})();`;


/** 顶层页面状态总线：只接受当前 objectId 的 iframe 事件，并保留时间戳供旧事件过滤。 */
export function buildVideoTopBusScript(objectId: string): string {
  return `(() => {
    if (window.top !== window) return;
    const OBJECT_ID = ${JSON.stringify(String(objectId || ''))};
    const bus = window.__studyVideoBus = { epoch: Date.now(), frames: {} };
    window.addEventListener('message', (ev) => {
      try {
        const d = ev && ev.data;
        if (!d || d.__studyVideoEvent !== true || String(d.objectId || '') !== OBJECT_ID) return;
        bus.frames[String(d.frameId || '')] = { state: d.state || {}, at: Number(d.at) || Date.now() };
        const keys = Object.keys(bus.frames);
        if (keys.length > 12) keys.slice(0, keys.length - 12).forEach((k) => delete bus.frames[k]);
      } catch (e) {}
    });
  })();`;
}

/** 子 iframe 定时汇报页面状态；顶层通过 postMessage 汇总，解决跨进程 iframe 顶层读不到 DOM 的问题。 */
export function buildVideoFrameReporterScript(objectId: string): string {
  return `(() => {
    if (window.top === window) return;
    const OBJECT_ID = ${JSON.stringify(String(objectId || ''))};
    const FRAME_ID = Math.random().toString(36).slice(2) + '-' + Date.now();
    function report() {
      try {
        const state = JSON.parse(${VIDEO_PAGE_STATE_EXPRESSION});
        if (state && (state.quiz || state.annotation || (state.antispider && state.antispider.blocked))) {
          window.top.postMessage({ __studyVideoEvent: true, objectId: OBJECT_ID, frameId: FRAME_ID, state, at: Date.now() }, '*');
        }
      } catch (e) {}
    }
    setInterval(report, 1200);
    setTimeout(report, 300);
  })();`;
}
