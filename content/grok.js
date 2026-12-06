// AI Discuss - Grok Content Script
(function () {
  'use strict';
  const AI_TYPE = 'grok';
  let lastCaptured = '';
  let sendTime = 0;

  function send(message) {
    try { chrome.runtime.sendMessage(message); } catch (_) {}
  }

  send({ type: 'CONTENT_SCRIPT_READY', aiType: AI_TYPE });

  chrome.runtime.onMessage.addListener((message, sender, respond) => {
    if (message.type === 'PING') { respond({ pong: true }); return true; }
    if (message.type === 'GET_LATEST_RESPONSE') { respond({ content: latestResponse() }); return true; }
    if (message.type === 'INJECT_MESSAGE') {
      inject(message.message).then(() => respond({ success: true }))
        .catch(error => respond({ success: false, error: error.message }));
      return true;
    }
  });

  function visible(el) {
    return !!el && !!(el.offsetWidth || el.offsetHeight || el.getClientRects().length);
  }

  function findInput() {
    const selectors = [
      'textarea[placeholder]', 'textarea',
      '[contenteditable="true"][role="textbox"]', '[contenteditable="true"]'
    ];
    for (const selector of selectors) {
      const el = [...document.querySelectorAll(selector)].find(visible);
      if (el) return el;
    }
    return null;
  }

  function findSendButton(input) {
    const buttons = [...document.querySelectorAll('button')].filter(visible);
    const labelled = buttons.find(button => {
      const label = (button.getAttribute('aria-label') || '') + ' ' +
        (button.getAttribute('data-testid') || '');
      return /send|submit/i.test(label) && !button.disabled;
    });
    if (labelled) return labelled;
    const form = input && input.closest('form');
    if (form) {
      const candidate = [...form.querySelectorAll('button')]
        .find(button => visible(button) && !button.disabled);
      if (candidate) return candidate;
    }
    return buttons.find(button => !button.disabled &&
      /send/i.test(button.textContent || '')) || null;
  }

  async function inject(text) {
    const input = findInput();
    if (!input) throw new Error('Grok mesaj kutusu bulunamadı. grok.com sekmesini yenileyin.');
    input.focus();
    if (input instanceof HTMLTextAreaElement || input instanceof HTMLInputElement) {
      const setter = Object.getOwnPropertyDescriptor(Object.getPrototypeOf(input), 'value')?.set;
      if (setter) setter.call(input, text);
      else input.value = text;
      input.dispatchEvent(new InputEvent('input', {
        bubbles: true, inputType: 'insertText', data: text
      }));
      input.dispatchEvent(new Event('change', { bubbles: true }));
    } else {
      input.textContent = text;
      input.dispatchEvent(new InputEvent('input', {
        bubbles: true, inputType: 'insertText', data: text
      }));
    }
    await new Promise(resolve => setTimeout(resolve, 250));
    const button = findSendButton(input);
    if (button) button.click();
    else input.dispatchEvent(new KeyboardEvent('keydown', {
      key: 'Enter', code: 'Enter', bubbles: true
    }));
    sendTime = Date.now();
    lastCaptured = '';
    pollResponse();
  }

  function latestResponse() {
    const selectors = [
      '[data-testid*="message"][data-testid*="assistant"]',
      '[data-message-author-role="assistant"]',
      '[role="assistant"]', 'main article',
      'main [class*="response"]', 'main [class*="message"]'
    ];
    for (const selector of selectors) {
      const nodes = [...document.querySelectorAll(selector)].filter(visible);
      const texts = nodes.map(node => (node.innerText || node.textContent || '').trim())
        .filter(value => value.length > 20);
      if (texts.length) return texts[texts.length - 1];
    }
    return null;
  }

  function pollResponse() {
    let previous = '';
    let stable = 0;
    let checks = 0;
    const timer = setInterval(() => {
      checks++;
      const current = latestResponse();
      if (current && current !== previous && Date.now() >= sendTime) {
        previous = current;
        stable = 0;
      } else if (current && current === previous) {
        stable++;
      }
      if (current && current.length > 20 && stable >= 4 && current !== lastCaptured) {
        lastCaptured = current;
        send({ type: 'RESPONSE_CAPTURED', aiType: AI_TYPE, content: current });
        clearInterval(timer);
      } else if (checks >= 180) {
        clearInterval(timer);
      }
    }, 1000);
  }
})();