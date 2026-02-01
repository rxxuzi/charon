/**
 * Charon - Ephemeral Chat System
 * Main JavaScript
 */

(function() {
  'use strict';

  // Mobile sidebar toggle
  function initSidebar() {
    const menuToggle = document.getElementById('menu-toggle');
    const leftSidebar = document.getElementById('left-sidebar');
    const overlay = document.getElementById('sidebar-overlay');

    if (menuToggle && leftSidebar) {
      menuToggle.addEventListener('click', function() {
        leftSidebar.classList.toggle('open');
        if (overlay) overlay.classList.toggle('open');
      });
    }

    if (overlay) {
      overlay.addEventListener('click', function() {
        if (leftSidebar) leftSidebar.classList.remove('open');
        overlay.classList.remove('open');
      });
    }
  }

  // File upload drag & drop
  function initFileUpload() {
    const area = document.getElementById('upload-area');
    const input = document.getElementById('file-input');
    const selected = document.getElementById('selected-file');

    if (!area || !input) return;

    input.addEventListener('change', function() {
      if (this.files.length > 0 && selected) {
        selected.textContent = this.files[0].name;
      }
    });

    area.addEventListener('dragover', function(e) {
      e.preventDefault();
      this.classList.add('dragover');
    });

    area.addEventListener('dragleave', function() {
      this.classList.remove('dragover');
    });

    area.addEventListener('drop', function(e) {
      e.preventDefault();
      this.classList.remove('dragover');
      if (e.dataTransfer.files.length > 0) {
        input.files = e.dataTransfer.files;
        if (selected) {
          selected.textContent = e.dataTransfer.files[0].name;
        }
      }
    });
  }

  // Escape HTML for safe display
  function escapeHtml(text) {
    const div = document.createElement('div');
    div.textContent = text;
    return div.innerHTML;
  }

  // WebSocket chat
  function initChat(roomId, myIdentity) {
    if (!roomId || !myIdentity) return;

    const messagesDiv = document.getElementById('messages');
    const input = document.getElementById('message-input');
    const sendBtn = document.getElementById('send-btn');
    let ws = null;

    function connect() {
      const protocol = location.protocol === 'https:' ? 'wss:' : 'ws:';
      const wsUrl = protocol + '//' + location.host + '/ws/' + roomId + '/' + myIdentity;
      ws = new WebSocket(wsUrl);

      ws.onopen = function() {
        console.log('Connected to chat as', myIdentity);
      };

      ws.onmessage = function(event) {
        try {
          const data = JSON.parse(event.data);
          if (data.type === 'message') {
            appendMessage(data);
          } else if (data.type === 'user_count') {
            updateUserCount(data.count, data.max);
          }
        } catch(e) {
          console.error('Parse error:', e);
        }
      };

      ws.onclose = function() {
        console.log('Disconnected. Reconnecting...');
        setTimeout(connect, 2000);
      };

      ws.onerror = function(err) {
        console.error('WebSocket error:', err);
      };
    }

    function appendMessage(data) {
      if (!messagesDiv) return;

      const div = document.createElement('div');
      div.className = 'message';
      const isMe = data.sender === myIdentity.substring(0, 8);
      div.innerHTML =
        '<div class="message-avatar"' + (isMe ? ' style="background: var(--accent); color: var(--accent-fg);"' : '') + '>' +
          data.sender.substring(0,2).toUpperCase() +
        '</div>' +
        '<div class="message-content">' +
          '<div class="message-header">' +
            '<span class="message-sender"' + (isMe ? ' style="color: var(--accent);"' : '') + '>' +
              escapeHtml(data.sender) + (isMe ? ' (you)' : '') +
            '</span>' +
            '<span class="message-time">just now</span>' +
          '</div>' +
          '<div class="message-text">' + escapeHtml(data.content).replace(/\n/g, '<br>') + '</div>' +
        '</div>';
      messagesDiv.appendChild(div);
      messagesDiv.scrollTop = messagesDiv.scrollHeight;
    }

    function updateUserCount(count, max) {
      const el = document.getElementById('user-count');
      if (el) {
        el.textContent = '(' + count + '/' + max + ')';
      }
    }

    function sendMessage() {
      const text = input ? input.value.trim() : '';
      if (text && ws && ws.readyState === WebSocket.OPEN) {
        ws.send(JSON.stringify({ type: 'text', content: text }));
        input.value = '';
      }
    }

    if (sendBtn) {
      sendBtn.addEventListener('click', sendMessage);
    }

    if (input) {
      input.addEventListener('keydown', function(e) {
        if (e.key === 'Enter' && !e.shiftKey) {
          e.preventDefault();
          sendMessage();
        }
      });
    }

    // Scroll to bottom on load
    if (messagesDiv) {
      messagesDiv.scrollTop = messagesDiv.scrollHeight;
    }

    // Connect
    connect();
  }

  // Expose functions globally
  window.Charon = {
    initSidebar: initSidebar,
    initFileUpload: initFileUpload,
    initChat: initChat,
    escapeHtml: escapeHtml
  };

  // Auto-init sidebar on DOMContentLoaded
  document.addEventListener('DOMContentLoaded', function() {
    initSidebar();
  });
})();
