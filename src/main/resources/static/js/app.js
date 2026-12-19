(() => {
  'use strict';

  const focusableSelector = 'a[href], button:not([disabled]), input:not([disabled]), select:not([disabled]), textarea:not([disabled]), [tabindex]:not([tabindex="-1"])';
  const motionDisabled = window.matchMedia('(prefers-reduced-motion: reduce)').matches;
  const disclosureMotionMs = motionDisabled ? 0 : 160;

  requestAnimationFrame(() => requestAnimationFrame(() => {
    const iconStylesheet = document.createElement('link');
    iconStylesheet.rel = 'stylesheet';
    iconStylesheet.href = 'https://cdnjs.cloudflare.com/ajax/libs/font-awesome/6.5.1/css/all.min.css';
    iconStylesheet.integrity = 'sha512-DTOQO9RWCH3ppGqcWaEA1BIZOC6xxalwEsw9c2QQeAIftl+Vegovlnee1c9QX4TctnWMn13TZye+giMm8e2LwA==';
    iconStylesheet.crossOrigin = 'anonymous';
    iconStylesheet.referrerPolicy = 'no-referrer';
    document.head.appendChild(iconStylesheet);
  }));

  function closeDisclosure(toggle, panel) {
    if (!toggle || !panel || toggle.getAttribute('aria-expanded') !== 'true') return;
    setDisclosure(toggle, panel, false);
    toggle.focus();
  }

  const navToggle = document.querySelector('[data-nav-toggle]');
  const navPanel = document.querySelector('[data-nav-panel]');
  const userToggle = document.querySelector('[data-user-menu-toggle]');
  const userPanel = document.querySelector('[data-user-menu-panel]');

  function setDisclosure(toggle, panel, open) {
    if (!toggle || !panel) return;
    const navDisclosure = toggle.matches('[data-nav-toggle]');
    if (open) {
      panel.hidden = false;
      panel.inert = false;
      panel.getBoundingClientRect();
      toggle.setAttribute('aria-expanded', 'true');
      return;
    }

    toggle.setAttribute('aria-expanded', 'false');
    panel.inert = navDisclosure
      ? window.matchMedia('(max-width: 1099px)').matches
      : true;
    if (!navDisclosure) {
      window.setTimeout(() => {
        if (toggle.getAttribute('aria-expanded') !== 'true') panel.hidden = true;
      }, disclosureMotionMs);
    }
  }

  if (navToggle && navPanel) {
    const updateNavInert = () => {
      navPanel.inert = window.matchMedia('(max-width: 1099px)').matches
        && navToggle.getAttribute('aria-expanded') !== 'true';
    };
    updateNavInert();
    window.matchMedia('(max-width: 1099px)').addEventListener('change', updateNavInert);
  }

  navToggle?.addEventListener('click', () => {
    const open = navToggle.getAttribute('aria-expanded') !== 'true';
    setDisclosure(navToggle, navPanel, open);
    navToggle.setAttribute('aria-label', open ? 'Close navigation menu' : 'Open navigation menu');
    const icon = navToggle.querySelector('i');
    if (icon) icon.className = open ? 'fas fa-xmark' : 'fas fa-bars';
    if (open) navPanel?.querySelector('a')?.focus();
  });
  userToggle?.addEventListener('click', () => {
    const open = userToggle.getAttribute('aria-expanded') !== 'true';
    setDisclosure(userToggle, userPanel, open);
    if (open) userPanel?.querySelector('a, button')?.focus();
  });
  navPanel?.addEventListener('click', event => {
    if (event.target.closest('a')) setDisclosure(navToggle, navPanel, false);
  });
  userPanel?.addEventListener('click', event => {
    if (event.target.closest('a, button')) setDisclosure(userToggle, userPanel, false);
  });

  document.addEventListener('click', event => {
    if (navToggle && navPanel && !event.target.closest('[data-app-nav]')) closeDisclosure(navToggle, navPanel);
    if (userToggle && userPanel && !event.target.closest('[data-user-menu]')) closeDisclosure(userToggle, userPanel);
  });

  document.addEventListener('keydown', event => {
    const openModal = document.querySelector('.modal-overlay.open');
    if (event.key === 'Escape' && openModal) {
      closeModal(openModal);
      return;
    }
    if (event.key === 'Tab' && openModal) {
      const items = [...openModal.querySelectorAll(focusableSelector)];
      const first = items[0];
      const last = items[items.length - 1];
      if (event.shiftKey && document.activeElement === first) {
        event.preventDefault();
        last?.focus();
      } else if (!event.shiftKey && document.activeElement === last) {
        event.preventDefault();
        first?.focus();
      }
      return;
    }
    if (event.key === 'Escape') {
      if (userToggle?.getAttribute('aria-expanded') === 'true') closeDisclosure(userToggle, userPanel);
      else if (navToggle?.getAttribute('aria-expanded') === 'true') closeDisclosure(navToggle, navPanel);
    }
  });

  document.addEventListener('click', event => {
    const row = event.target.closest('[data-slot-row]');
    if (!row || event.target.closest('input, label, button, a, select, textarea')) return;
    const radio = row.querySelector('input[type="radio"]:not(:disabled)');
    if (!radio) return;
    radio.checked = true;
    radio.dispatchEvent(new Event('change', { bubbles: true }));
  });

  document.addEventListener('keydown', event => {
    if ((event.key !== 'Enter' && event.key !== ' ') || !event.target.matches('[data-slot-row]')) return;
    event.preventDefault();
    const radio = event.target.querySelector('input[type="radio"]:not(:disabled)');
    if (!radio) return;
    radio.checked = true;
    radio.dispatchEvent(new Event('change', { bubbles: true }));
  });

  let lastModalTrigger = null;

  function openModal(modal, trigger) {
    if (!modal) return;
    lastModalTrigger = trigger;
    modal.classList.add('open');
    modal.setAttribute('aria-hidden', 'false');
    const first = modal.querySelector(focusableSelector);
    first?.focus();
  }

  function closeModal(modal) {
    if (!modal) return;
    modal.classList.remove('open');
    modal.setAttribute('aria-hidden', 'true');
    lastModalTrigger?.focus();
    lastModalTrigger = null;
  }

  document.addEventListener('click', event => {
    const opener = event.target.closest('[data-modal-open]');
    if (opener) {
      const modal = document.getElementById(opener.dataset.modalOpen);
      if (modal) openModal(modal, opener);
      return;
    }
    const closer = event.target.closest('[data-modal-close]');
    if (closer) {
      closeModal(document.getElementById(closer.dataset.modalClose));
      return;
    }
    if (event.target.matches('[data-modal-dismiss]')) closeModal(event.target);
    if (event.target.closest('[data-action="add-medicine-row"]')) addMedicineRow();
  });

  function addMedicineRow() {
    const rows = document.getElementById('medicine-rows');
    const template = rows?.querySelector('.medicine-row');
    if (!rows || !template) return;
    const copy = template.cloneNode(true);
    copy.querySelectorAll('select, input').forEach(field => { field.value = ''; });
    rows.appendChild(copy);
    copy.querySelector('select, input')?.focus();
  }

  document.querySelectorAll('[data-role-preview]').forEach(role => {
    const activate = () => {
      document.querySelectorAll('[data-role-preview]').forEach(item => {
        const selected = item === role;
        item.classList.toggle('active', selected);
        item.setAttribute('aria-pressed', String(selected));
      });
    };
    role.addEventListener('click', activate);
    role.addEventListener('keydown', event => {
      if (event.key === 'Enter' || event.key === ' ') {
        event.preventDefault();
        activate();
      }
    });
  });

  document.querySelectorAll('[data-password-toggle]').forEach(toggle => {
    toggle.addEventListener('click', () => {
      const input = document.getElementById(toggle.getAttribute('aria-controls'));
      if (!input) return;
      const show = input.type === 'password';
      input.type = show ? 'text' : 'password';
      const icon = toggle.querySelector('i');
      if (icon) icon.className = show ? 'fas fa-eye-slash' : 'fas fa-eye';
      toggle.setAttribute('aria-label', show ? 'Hide password' : 'Show password');
    });
  });

  document.querySelectorAll('#profile-form').forEach(form => {
    const password = form.querySelector('[name="newPassword"]');
    const confirmation = form.querySelector('[name="confirmPassword"]');
    if (!password || !confirmation) return;
    const validate = () => {
      confirmation.setCustomValidity(password.value && password.value !== confirmation.value
        ? 'Passwords do not match.' : '');
    };
    password.addEventListener('input', validate);
    confirmation.addEventListener('input', validate);
    form.addEventListener('submit', event => {
      validate();
      if (!form.checkValidity()) {
        event.preventDefault();
        form.reportValidity();
      }
    });
  });

  document.querySelectorAll('.alert').forEach(alert => {
    if (!alert.hasAttribute('role')) {
      alert.setAttribute('role', alert.matches('.alert-danger, .alert-error') ? 'alert' : 'status');
    }
    alert.setAttribute('aria-live', alert.getAttribute('role') === 'alert' ? 'assertive' : 'polite');
    alert.setAttribute('aria-atomic', 'true');
    if (!alert.querySelector('i')) {
      const icons = [
        ['.alert-success', 'fa-circle-check'],
        ['.alert-info', 'fa-circle-info'],
        ['.alert-warning', 'fa-triangle-exclamation'],
        ['.alert-danger, .alert-error', 'fa-circle-exclamation']
      ];
      const iconName = icons.find(([selector]) => alert.matches(selector))?.[1];
      if (iconName) {
        const icon = document.createElement('i');
        icon.className = `fas ${iconName}`;
        icon.setAttribute('aria-hidden', 'true');
        alert.insertBefore(icon, alert.firstChild);
      }
    }
    const close = document.createElement('button');
    close.type = 'button';
    close.className = 'alert-close';
    close.setAttribute('aria-label', 'Dismiss notification');
    const closeIcon = document.createElement('i');
    closeIcon.className = 'fas fa-xmark';
    closeIcon.setAttribute('aria-hidden', 'true');
    close.appendChild(closeIcon);
    alert.appendChild(close);
    let timeout;
    const dismiss = () => {
      alert.classList.add('is-dismissing');
      window.setTimeout(() => alert.remove(), motionDisabled ? 0 : 200);
    };
    const startTimer = () => {
      window.clearTimeout(timeout);
      timeout = window.setTimeout(dismiss, 5000);
    };
    const pauseTimer = () => window.clearTimeout(timeout);
    close.addEventListener('click', dismiss);
    alert.addEventListener('mouseenter', pauseTimer);
    alert.addEventListener('mouseleave', startTimer);
    alert.addEventListener('focusin', pauseTimer);
    alert.addEventListener('focusout', event => {
      if (!alert.contains(event.relatedTarget)) startTimer();
    });
    startTimer();
  });

  const confirmDialog = document.querySelector('[data-confirm-dialog]');
  let pendingForm = null;
  let pendingSubmitter = null;
  const confirmTitle = confirmDialog?.querySelector('[data-confirm-title]');
  const confirmMessage = confirmDialog?.querySelector('[data-confirm-message]');
  const confirmAccept = confirmDialog?.querySelector('[data-confirm-accept]');

  function closeConfirmDialog(value) {
    if (!confirmDialog?.open) return;
    confirmDialog.classList.add('is-closing');
    window.setTimeout(() => {
      if (confirmDialog.open) confirmDialog.close(value);
      confirmDialog.classList.remove('is-closing');
    }, motionDisabled ? 0 : 160);
  }

  document.addEventListener('submit', event => {
    const form = event.target;
    if (!(form instanceof HTMLFormElement)) return;
    const message = form.dataset.confirm || form.dataset.confirmMessage;
    if (!message || form.dataset.confirmed === 'true') {
      if (form.dataset.confirmed === 'true') delete form.dataset.confirmed;
      return;
    }
    event.preventDefault();
    if (!confirmDialog || typeof confirmDialog.showModal !== 'function') {
      if (window.confirm(message)) {
        form.dataset.confirmed = 'true';
        form.requestSubmit(event.submitter);
      }
      return;
    }
    pendingForm = form;
    pendingSubmitter = event.submitter;
    if (confirmTitle) confirmTitle.textContent = form.dataset.confirmTitle || 'Confirm action';
    if (confirmMessage) confirmMessage.textContent = message;
    confirmDialog.showModal();
    confirmAccept?.focus();
  }, true);

  confirmDialog?.addEventListener('keydown', event => {
    if (event.key !== 'Tab') return;
    const items = [...confirmDialog.querySelectorAll(focusableSelector)];
    const first = items[0];
    const last = items[items.length - 1];
    if (event.shiftKey && document.activeElement === first) {
      event.preventDefault();
      last?.focus();
    } else if (!event.shiftKey && document.activeElement === last) {
      event.preventDefault();
      first?.focus();
    }
  });
  confirmDialog?.addEventListener('cancel', event => {
    event.preventDefault();
    closeConfirmDialog('cancel');
  });
  confirmDialog?.addEventListener('close', () => {
    const form = pendingForm;
    const submitter = pendingSubmitter;
    pendingForm = null;
    pendingSubmitter = null;
    if (confirmDialog.returnValue !== 'confirm' || !form) return;
    form.dataset.confirmed = 'true';
    form.requestSubmit(submitter || undefined);
  });

  document.addEventListener('click', event => {
    const accept = event.target.closest('[data-confirm-accept]');
    const cancel = event.target.closest('[data-confirm-cancel]');
    if (accept && confirmDialog?.open) {
      event.preventDefault();
      closeConfirmDialog('confirm');
    } else if (cancel && confirmDialog?.open) {
      event.preventDefault();
      closeConfirmDialog('cancel');
    }
  });

  document.addEventListener('submit', event => {
    const form = event.target;
    if (!(form instanceof HTMLFormElement) || event.defaultPrevented || form.id === 'chat-form') return;
    if (form.method.toLowerCase() !== 'post') return;
    form.setAttribute('aria-busy', 'true');
    form.querySelectorAll('button:not([type]), button[type="submit"], input[type="submit"]').forEach(button => {
      if (button.disabled) return;
      button.disabled = true;
      button.dataset.submitLockDisabled = 'true';
      if (button instanceof HTMLButtonElement) {
        const spinner = document.createElement('span');
        spinner.className = 'button-spinner';
        spinner.setAttribute('aria-hidden', 'true');
        button.appendChild(spinner);
      }
    });
  });

  window.addEventListener('pageshow', () => {
    document.querySelectorAll('form[aria-busy="true"]').forEach(form => {
      form.removeAttribute('aria-busy');
      form.querySelectorAll('[data-submit-lock-disabled="true"]').forEach(button => {
        button.disabled = false;
        delete button.dataset.submitLockDisabled;
        button.querySelector('.button-spinner')?.remove();
      });
    });
  });

  const chatKey = 'clinic.assistant';
  function forgetChat() {
    try {
      sessionStorage.removeItem(chatKey);
    } catch {
      // Storage may be disabled in private browsing.
    }
  }
  if (document.getElementById('login-form')) forgetChat();
  document.querySelector('.logout-form')?.addEventListener('submit', forgetChat);

  const chatForm = document.getElementById('chat-form');
  if (chatForm) {
    const input = document.getElementById('chat-input');
    const sendButton = document.getElementById('send-chat');
    const messages = document.getElementById('chat-messages');
    const clearButton = document.getElementById('clear-chat');
    const greeting = messages.firstElementChild.cloneNode(true);
    const scope = chatForm.dataset.chatScope;
    let conversation = [];
    let activeRequest;

    function restoreChat() {
      messages.replaceChildren(greeting);
      conversation = [];
      try {
        const saved = JSON.parse(sessionStorage.getItem(chatKey));
        if (!saved) return;
        if (!scope || saved.scope !== scope || !Array.isArray(saved.turns)) {
          forgetChat();
          return;
        }
        conversation = saved.turns.filter(turn => ['user', 'assistant'].includes(turn?.role)
          && typeof turn.content === 'string');
      } catch {
        forgetChat();
      }
      for (const turn of conversation) addMessage(turn);
      if (conversation.at(-1)?.role === 'user') {
        addMessage({ role: 'assistant', content: 'Your last request was interrupted. Send it again to continue.' });
      }
    }

    function remember(turn) {
      addMessage(turn);
      conversation.push(turn);
      if (!scope) return;
      try {
        sessionStorage.setItem(chatKey, JSON.stringify({ scope, turns: conversation }));
      } catch {
        // Keep the current conversation usable without leaving an older copy behind.
        forgetChat();
      }
    }

    function stopRequest() {
      activeRequest?.abort();
      activeRequest = null;
      sendButton.disabled = false;
      input.disabled = false;
    }

    function cleanAssistantText(text) {
      return String(text)
        .replace(/\*/g, '')
        .replace(/\s*—\s*/g, ', ')
        .replace(/,\s*,+/g, ', ')
        .replace(/\s+([,.;!?])/g, '$1')
        .replace(/,\s*([.!?])/g, '$1')
        .replace(/^,\s*|,\s*$/g, '')
        .trim();
    }

    function addMessage({ role, content, urgency, suggestedBooking: booking }) {
      const wrapper = document.createElement('div');
      wrapper.className = `assistant-message ${role === 'user' ? 'assistant-message-user' : 'assistant-message-bot'}`;
      if (role === 'assistant' && urgency === 'EMERGENCY') {
        const notice = document.createElement('div');
        notice.className = 'assistant-emergency-notice';
        notice.setAttribute('role', 'alert');
        notice.textContent = 'Emergency: Please seek immediate medical help.';
        wrapper.appendChild(notice);
      }
      const bubble = document.createElement('div');
      bubble.className = 'assistant-bubble';
      bubble.textContent = content;
      wrapper.appendChild(bubble);
      if (role === 'assistant' && urgency !== 'EMERGENCY' && booking
          && Number.isSafeInteger(booking.offeringId) && booking.offeringId > 0
          && typeof booking.offeringName === 'string') {
        const link = document.createElement('a');
        link.className = 'assistant-booking-link';
        link.href = `/patient/appointments/book?offeringId=${booking.offeringId}`;
        link.textContent = `Book: ${booking.offeringName}`;
        wrapper.appendChild(link);
      }
      const caption = document.createElement('time');
      caption.textContent = role === 'user' ? 'You' : 'Clinic Assistant';
      wrapper.appendChild(caption);
      messages.appendChild(wrapper);
      messages.scrollTop = messages.scrollHeight;
      return wrapper;
    }

    async function sendMessage(text) {
      const message = text.trim();
      if (!message || sendButton.disabled) return;
      const history = conversation.slice(-8).map(({ role, content }) => ({ role, content }));
      const request = new AbortController();
      activeRequest = request;
      remember({ role: 'user', content: message });
      input.value = '';
      sendButton.disabled = true;
      input.disabled = true;
      const pending = addMessage({ role: 'assistant', content: 'Preparing an answer…' });
      pending.classList.add('assistant-message-pending');
      const csrfToken = document.querySelector('meta[name="csrf-token"]')?.content;
      const csrfHeader = document.querySelector('meta[name="csrf-header"]')?.content;
      try {
        const response = await fetch('/patient/api/chat', {
          method: 'POST',
          headers: { 'Content-Type': 'application/json', [csrfHeader]: csrfToken },
          signal: request.signal,
          body: JSON.stringify({ message, history })
        });
        const data = await response.json();
        if (request.signal.aborted) return;
        if (typeof data.reply !== 'string') throw new Error();
        remember({ role: 'assistant', content: cleanAssistantText(data.reply),
          urgency: data.urgency, suggestedBooking: data.suggestedBooking });
      } catch {
        if (!request.signal.aborted) {
          remember({ role: 'assistant', content: 'There was a connection problem. Please try again.' });
        }
      } finally {
        pending.remove();
        if (activeRequest === request) {
          activeRequest = null;
          sendButton.disabled = false;
          input.disabled = false;
          input.focus();
        }
      }
    }

    if (performance.getEntriesByType('navigation')[0]?.type === 'reload') forgetChat();
    restoreChat();
    window.addEventListener('pagehide', () => {
      stopRequest();
      messages.replaceChildren();
      conversation = [];
    });
    window.addEventListener('pageshow', event => {
      if (event.persisted) restoreChat();
    });

    chatForm.addEventListener('submit', event => {
      event.preventDefault();
      sendMessage(input.value);
    });
    input.addEventListener('keydown', event => {
      if (event.key === 'Enter' && !event.shiftKey) {
        event.preventDefault();
        chatForm.requestSubmit();
      }
    });
    document.querySelectorAll('.assistant-suggestion').forEach(button => {
      button.addEventListener('click', () => sendMessage(button.textContent));
    });
    clearButton?.addEventListener('click', () => {
      stopRequest();
      forgetChat();
      conversation = [];
      messages.replaceChildren(greeting);
      input.value = '';
      input.focus();
    });
  }
})();
