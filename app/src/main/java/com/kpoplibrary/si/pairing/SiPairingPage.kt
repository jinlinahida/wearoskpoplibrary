package com.kpoplibrary.si.pairing

import com.kpoplibrary.si.SiProviderPresets

internal fun renderSiPairingPage(): String {
    val options = SiProviderPresets.all.joinToString("\n") { preset ->
        val url = preset.defaultBaseUrl.escapeHtml()
        val model = preset.defaultModel.orEmpty().escapeHtml()
        """<option value="${preset.providerId.id}" data-url="$url" data-model="$model">${preset.displayName.escapeHtml()}</option>"""
    }
    return """
        <!doctype html>
        <html lang="zh-CN">
        <head>
          <meta charset="utf-8">
          <meta name="viewport" content="width=device-width, initial-scale=1">
          <title>Wearfinder · SI 配对</title>
          <style>
            :root {
              color-scheme: dark;
              --page: #101419;
              --text: #f2f5f7;
              --muted: #adb9c2;
              --edge: #3a4854;
              --field: #171f27;
              --accent: #c8e4f4;
              font: 16px/1.5 -apple-system, BlinkMacSystemFont, "Segoe UI", "PingFang SC",
                "Microsoft YaHei", sans-serif;
            }
            * { box-sizing: border-box; }
            [hidden] { display: none !important; }
            body {
              margin: 0;
              min-height: 100vh;
              min-height: 100svh;
              background: radial-gradient(ellipse at 50% 0, #25323e 0, var(--page) 570px) no-repeat var(--page);
              color: var(--text);
            }
            main {
              width: min(100%, 33rem);
              margin-inline: auto;
              padding: clamp(30px, 8vh, 80px) clamp(16px, 5vw, 28px) 30px;
            }
            header { margin: 0 2px 24px; }
            .brand { color: var(--accent); font-size: .875rem; font-weight: 650; }
            h1 { margin: 7px 0 8px; font-size: clamp(2.125rem, 7vw, 2.875rem); line-height: 1.16; }
            p { margin: 0; }
            .intro, .network, .hint { color: var(--muted); }
            .panel {
              border: 1px solid var(--edge);
              border-top-color: #536574;
              border-radius: 23px;
              padding: clamp(16px, 5vw, 26px);
              background: linear-gradient(145deg, #26313b, #1b232c 75%);
              box-shadow: 0 15px 38px #080d1355;
            }
            fieldset { margin: 0; padding: 0; min-inline-size: 0; border: 0; }
            .fields { display: grid; gap: 17px; }
            label { display: block; margin-bottom: 6px; font-size: .875rem; font-weight: 650; }
            input, select, button { font: inherit; }
            input, select {
              width: 100%;
              min-width: 0;
              min-height: 48px;
              padding: 10px 12px;
              border: 1px solid var(--edge);
              border-radius: 11px;
              background: var(--field);
              color: var(--text);
              font-size: 1rem;
            }
            select { appearance: none; padding-inline-end: 35px; }
            .select-wrap, .key-wrap { position: relative; }
            .select-wrap::after, summary::after {
              content: "";
              width: 8px;
              height: 8px;
              border: solid var(--accent);
              border-width: 0 1.5px 1.5px 0;
              transform: rotate(45deg);
            }
            .select-wrap::after { position: absolute; inset: 17px 16px auto auto; pointer-events: none; }
            .key-wrap input { padding-inline-end: 66px; }
            .reveal {
              position: absolute;
              inset: 2px 3px 2px auto;
              min-width: 58px;
              border: 0;
              border-radius: 8px;
              background: transparent;
              color: var(--accent);
              font-size: .875rem;
            }
            .hint { font-size: .8125rem; margin-top: 7px; overflow-wrap: anywhere; }
            details { border-block: 1px solid var(--edge); }
            summary {
              min-height: 52px;
              display: flex;
              align-items: center;
              justify-content: space-between;
              gap: 10px;
              padding: 8px 5px 8px 0;
              cursor: pointer;
              list-style: none;
            }
            summary::-webkit-details-marker { display: none; }
            summary::after { flex: 0 0 auto; margin: -4px 3px 0 0; }
            details[open] summary::after { transform: rotate(225deg); margin-top: 4px; }
            .summary-text { min-width: 0; }
            .summary-title { font-size: .875rem; font-weight: 600; }
            .summary-model { display: block; color: var(--muted); font-size: .8125rem; overflow-wrap: anywhere; }
            .advanced-fields { padding: 4px 0 16px; }
            .save {
              width: 100%;
              min-height: 50px;
              padding: 9px 14px;
              background: var(--accent);
              color: #122531;
              border: 0;
              border-radius: 11px;
              font-weight: 700;
            }
            button { cursor: pointer; }
            button:disabled { opacity: .65; cursor: default; }
            :focus-visible { outline: 2px solid #a5d7f5; outline-offset: 3px; }
            .message { margin-top: 13px; color: var(--muted); font-size: .875rem; overflow-wrap: anywhere; }
            .message:empty { display: none; }
            .message[data-error] { color: #ffc1b9; }
            .done h2 { margin: 0 0 6px; font-size: 1.375rem; }
            .done p { color: var(--muted); }
            .network { margin: 14px 2px 0; font-size: .8125rem; }
          </style>
        </head>
        <body>
          <main>
            <header>
              <div class="brand">Wearfinder</div>
              <h1>SI 配对</h1>
              <p class="intro">选择服务商，将配置发送到手表。</p>
            </header>
            <section class="panel" aria-label="服务商配置">
              <form id="form" autocomplete="off">
                <fieldset class="fields" id="fields">
                  <div>
                    <label for="provider">服务商</label>
                    <div class="select-wrap">
                      <select id="provider">
                        $options
                      </select>
                    </div>
                  </div>
                  <div>
                    <label for="apiKey">API Key</label>
                    <div class="key-wrap">
                      <input id="apiKey" type="password" autocomplete="off" autocapitalize="off"
                        spellcheck="false" maxlength="4096" required>
                      <button id="reveal" class="reveal" type="button" aria-controls="apiKey">显示</button>
                    </div>
                  </div>
                  <details id="advanced">
                    <summary><span class="summary-text"><span class="summary-title">服务地址与模型</span>
                      <span id="selectedModel" class="summary-model"></span></span></summary>
                    <div class="fields advanced-fields">
                      <div>
                        <label for="baseUrl">Base URL</label>
                        <input id="baseUrl" type="url" inputmode="url" autocapitalize="off"
                          spellcheck="false" aria-describedby="addressHint">
                        <p id="addressHint" class="hint">请输入 HTTPS 地址。</p>
                      </div>
                      <div>
                        <label for="model">模型 ID</label>
                        <input id="model" type="text" autocapitalize="off" spellcheck="false"
                          aria-describedby="modelHint">
                        <p class="hint" id="modelHint"></p>
                      </div>
                    </div>
                  </details>
                  <button class="save" id="submit" type="submit">保存到手表</button>
                </fieldset>
              </form>
              <p id="result" class="message" role="status" aria-atomic="true"></p>
              <div class="done" id="done" tabindex="-1" hidden>
                <h2>配置已保存</h2>
                <p>回到手表，在 SI 设置里测试连接。</p>
              </div>
            </section>
            <p id="network" class="network">配对时，手机和手表需连接同一 Wi-Fi。</p>
          </main>
          <script>
            const form = document.getElementById('form');
            const fields = document.getElementById('fields');
            const provider = document.getElementById('provider');
            const key = document.getElementById('apiKey');
            const reveal = document.getElementById('reveal');
            const advanced = document.getElementById('advanced');
            const baseUrl = document.getElementById('baseUrl');
            const model = document.getElementById('model');
            const selectedModel = document.getElementById('selectedModel');
            const addressHint = document.getElementById('addressHint');
            const modelHint = document.getElementById('modelHint');
            const submit = document.getElementById('submit');
            const result = document.getElementById('result');
            const done = document.getElementById('done');
            const token = location.hash.slice(1);

            function report(message, error = false) {
              result.toggleAttribute('data-error', error);
              result.textContent = message;
            }

            function updateModelSummary() {
              selectedModel.textContent = model.value.trim() || model.placeholder || '需要填写';
            }

            function applyPreset() {
              const preset = provider.selectedOptions[0].dataset;
              const custom = provider.value === 'custom';
              baseUrl.required = model.required = custom;
              baseUrl.value = preset.url;
              baseUrl.placeholder = preset.url || 'https://';
              model.value = '';
              model.placeholder = preset.model;
              if (custom) advanced.open = true;
              addressHint.textContent = provider.value === 'moonshot'
                ? '中国站默认使用 api.moonshot.cn，国际站可填写 https://api.moonshot.ai/v1。'
                : '请输入服务商提供的 HTTPS 地址。';
              modelHint.textContent = custom ? '填写服务商提供的模型 ID。' : '留空使用预设模型。';
              updateModelSummary();
            }

            function showKey(visible) {
              key.type = visible ? 'text' : 'password';
              reveal.textContent = visible ? '隐藏' : '显示';
            }

            provider.addEventListener('change', () => {
              key.value = '';
              showKey(false);
              report('');
              applyPreset();
            });
            model.addEventListener('input', updateModelSummary);
            reveal.addEventListener('click', () => showKey(key.type === 'password'));
            form.addEventListener('invalid', (event) => {
              if (advanced.contains(event.target)) advanced.open = true;
            }, true);
            applyPreset();
            if (!token) {
              fields.disabled = true;
              report('配对凭证缺失，请重新扫描手表上的二维码。', true);
            }

            form.addEventListener('submit', async (event) => {
              event.preventDefault();
              if (!token || fields.disabled) return;
              const apiKey = key.value.trim();
              if (!apiKey) {
                report('请输入 API Key。', true);
                key.focus();
                return;
              }
              const body = JSON.stringify({
                token, providerId: provider.value, apiKey,
                baseUrl: baseUrl.value.trim(), model: model.value.trim()
              });
              showKey(false);
              fields.disabled = true;
              submit.textContent = '正在保存…';
              report('正在将配置发送到手表…');
              try {
                const response = await fetch('/api/config', {
                  method: 'POST',
                  headers: { 'Content-Type': 'application/json' },
                  body
                });
                const data = await response.json();
                if (response.ok) {
                  key.value = '';
                  report('');
                  form.hidden = true;
                  document.getElementById('network').hidden = true;
                  done.hidden = false;
                  done.focus();
                } else {
                  report(data.message || '保存失败，请检查配置后重试。', true);
                }
              } catch (_) {
                report('连接失败，请确认手机与手表仍在同一 Wi-Fi。', true);
              } finally {
                fields.disabled = false;
                submit.textContent = '保存到手表';
                if (!form.hidden) submit.focus();
              }
            });
          </script>
        </body>
        </html>
    """.trimIndent()
}

private fun String.escapeHtml(): String =
    replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
