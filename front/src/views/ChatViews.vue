<script setup>
import { ref ,computed } from 'vue'
import MarkdownIt  from "markdown-it";
import DOMPurify from 'dompurify'
import { api } from '@/utils/api'

const input = ref('')
const sessionId = ref(null)
const style = ref('严谨')
const content = ref('')
const error = ref('')
const streaming = ref(false)
const messageId = ref('')
const conversationId = ref(sessionStorage.getItem('conversationId') || createConversationId())
const firstTokenMs = ref(null)
const serverFirstTokenMs = ref(null)
const waitingMs = ref(0)
const finishReason = ref('')
const truncated = ref(false)
const errorTraceId = ref('')
const composing = ref(false)
const md = new MarkdownIt({
  html: false,      // 禁止原始 HTML，先挡一层 XSS
  linkify: true,    // 自动识别链接
  breaks: true      // 单个换行也换行，适合聊天
})
const renderedContent = computed(() =>
    DOMPurify.sanitize(md.render(content.value))
)
const firstTokenText = computed(() => {
  if (firstTokenMs.value !== null) return `${firstTokenMs.value} ms`
  return streaming.value ? `等待中 ${(waitingMs.value / 1000).toFixed(1)} s` : '-'
})
const firstTokenState = computed(() => {
  if (firstTokenMs.value === null) return ''
  return firstTokenMs.value <= 3000 ? 'ok' : 'slow'
})
const finishReasonText = computed(() => {
  switch (finishReason.value) {
    case '':
      return '-'
    case 'stop':
      return 'stop（正常完成）'
    case 'length':
      return 'length（被截断）'
    default:
      return finishReason.value
  }
})
let controller = null
let waitTimer = null
let startedAt = 0

function startWaitTimer() {
  stopWaitTimer()
  waitingMs.value = 0
  waitTimer = setInterval(() => {
    waitingMs.value = Math.round(performance.now() - startedAt)
  }, 100)
}

function stopWaitTimer() {
  if (waitTimer) {
    clearInterval(waitTimer)
    waitTimer = null
  }
}

function createConversationId() {
  const id = crypto.randomUUID ? crypto.randomUUID() : `c-${Date.now()}`
  sessionStorage.setItem('conversationId', id)
  return id
}

function resetConversation() {
  if (streaming.value) return
  conversationId.value = createConversationId()
  content.value = ''
  error.value = ''
  errorTraceId.value = ''
  messageId.value = ''
  firstTokenMs.value = null
  serverFirstTokenMs.value = null
  waitingMs.value = 0
  finishReason.value = ''
  truncated.value = false
  stopWaitTimer()
}

async function send() {
  if (!input.value.trim() || streaming.value) return
  content.value = ''
  error.value = ''
  errorTraceId.value = ''
  messageId.value = ''
  firstTokenMs.value = null
  serverFirstTokenMs.value = null
  finishReason.value = ''
  truncated.value = false
  streaming.value = true
  startedAt = performance.now()
  startWaitTimer()
  controller = new AbortController()
  let ended = false
  try {
    // 首轮建会话，后续追问复用同一 sessionId，消息归到同一条历史
    if (!sessionId.value) {
      const s = await api('/api/sessions', {
        method: 'POST',
        body: JSON.stringify({ title: input.value.trim().slice(0, 30), scene: 'CHAT' }),
      })
      sessionId.value = s.id
    }
    const response = await fetch('/api/chat/stream', {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Authorization: `Bearer ${localStorage.getItem('token')}`,
      },
      body: JSON.stringify({
        message: input.value,
        style: style.value,
        conversationId: conversationId.value,
        sessionId: sessionId.value
      }),
      signal: controller.signal
    })

    if (!response.ok) {
      // 400/502 走的是 JSON 响应，不是 SSE，别丢掉后端的 message
      let message = `HTTP ${response.status}`
      try {
        const body = await response.json()
        if (body?.message) message = body.message
        if (body?.traceId) errorTraceId.value = body.traceId
      } catch {
        // 响应体不是 JSON，保留状态码提示
      }
      throw new Error(message)
    }
    if (!response.body) {
      throw new Error('当前浏览器不支持流式响应')
    }
    const reader = response.body.getReader()
    const decoder = new TextDecoder('utf-8')
    let buffer = ''
    while (true) {
      const { done, value } = await reader.read()
      if (done) break
      // 流式解码：半个中文字符会留到下一次
      buffer += decoder.decode(value, { stream: true })
      // 空行分帧；最后一段可能不完整，留在 buffer
      const frames = buffer.split(/\r?\n\r?\n/)
      buffer = frames.pop() ?? ''
      for (const frame of frames) {
        let event = 'message'
        const dataLines = []
        for (const line of frame.split(/\r?\n/)) {
          if (!line || line.startsWith(':')) continue
          if (line.startsWith('event:')) {
            event = line.slice(6).trim()
          } else if (line.startsWith('data:')) {
            dataLines.push(line.slice(5).replace(/^ /, ''))
          }
        }
        if (dataLines.length === 0) continue
        const raw = dataLines.join('\n')
        let data
        try {
          data = JSON.parse(raw)
        } catch {
          data = raw
        }
        if (event === 'meta') {
          messageId.value = data.messageId ?? ''
          if (data.conversationId) {
            conversationId.value = data.conversationId
            sessionStorage.setItem('conversationId', data.conversationId)
          }
        } else if (event === 'token') {
          if (firstTokenMs.value === null) {
            firstTokenMs.value = Math.round(performance.now() - startedAt)
            stopWaitTimer()
          }
          content.value += data.delta ?? ''
        } else if (event === 'done') {
          ended = true
          serverFirstTokenMs.value = data.firstTokenMs ?? null
          finishReason.value = data.finishReason ?? ''
          truncated.value = data.finishReason === 'length'
        } else if (event === 'error') {
          ended = true
          error.value = data.message ?? '模型调用失败'
          errorTraceId.value = data.traceId ?? ''
        }
      }
    }
  } catch (e) {
    if (e.name !== 'AbortError') {
      error.value = e.message
    }
  } finally {
    stopWaitTimer()
    const aborted = controller?.signal.aborted ?? false
    if (!ended && !error.value && !aborted) {
      error.value = '连接意外结束，请重试'
    }
    streaming.value = false
    controller = null
  }
}
function stop() {
  controller?.abort()
}

function onEnter() {
  if (composing.value) return
  send()
}

function onCompositionStart() {
  composing.value = true
}

function onCompositionEnd() {
  composing.value = false
}
</script>

<template>
  <div class="page">
    <h1>流式对话测试</h1>

    <div class="row">
      <label>风格：</label>
      <select v-model="style">
        <option>严谨</option>
        <option>温和</option>
        <option>简洁</option>
      </select>
    </div>
    <textarea
        v-model="input"
        placeholder="输入问题，Enter 发送，Shift+Enter 换行"
        @keydown.enter.exact.prevent="onEnter"
        @compositionstart="onCompositionStart"
        @compositionend="onCompositionEnd"
    ></textarea>
    <div class="row">
      <button :disabled="streaming || !input.trim()" @click="send">发送</button>
      <button v-if="streaming" @click="stop">停止</button>
      <button :disabled="streaming" @click="resetConversation">新会话</button>
    </div>
    <div class="meta">
      <span>消息 ID：{{ messageId || '-' }}</span>
      <span>会话：{{ conversationId.slice(0, 8) }}</span>
      <span>首字：<b :class="firstTokenState">{{ firstTokenText }}</b></span>
      <span>后端首字：{{ serverFirstTokenMs === null ? '-' : serverFirstTokenMs + ' ms' }}</span>
      <span>结束原因：{{ finishReasonText }}</span>
    </div>
    <p v-if="truncated" class="warn">输出达到长度上限被截断（finishReason=length），请缩短问题或提高 max tokens</p>
    <p v-if="error" class="error">
      {{ error }}<span v-if="errorTraceId" class="trace">（traceId: {{ errorTraceId }}）</span>
    </p>
    <div v-if="streaming && !content" class="loading">正在等待首字：{{ (waitingMs / 1000).toFixed(1) }} s</div>
    <div class="output" v-html="renderedContent"></div>
  </div>
</template>
<style scoped>
.page {
  max-width: 820px;
  margin: 40px auto;
  padding: 0 16px;
  font-family: system-ui, sans-serif;
}
.row {
  display: flex;
  gap: 8px;
  align-items: center;
  flex-wrap: wrap;
  margin: 12px 0;
}

textarea {
  width: 100%;
  min-height: 100px;
  padding: 8px;
  box-sizing: border-box;
}
button {
  padding: 8px 16px;
}
.meta {
  display: flex;
  gap: 16px;
  flex-wrap: wrap;
  color: #666;
  font-size: 13px;
}

.meta .ok {
  color: #2e7d32;
}

.meta .slow {
  color: #c00;
}

.trace {
  color: #666;
  font-size: 12px;
}

.error {
  color: #c00;
}

.warn {
  color: #9a6700;
  background: #fff8e1;
  padding: 8px 12px;
  border-radius: 4px;
}

.output {
  background: #f6f6f6;
  padding: 12px;
  min-height: 140px;
  line-height: 1.7;
  word-break: break-word;
}

.output :deep(p) {
  margin: 0 0 10px;
}

.output :deep(ul),
.output :deep(ol) {
  padding-left: 22px;
}

.output :deep(pre) {
  background: #1e1e1e;
  color: #eee;
  padding: 12px;
  border-radius: 6px;
  overflow-x: auto;
}

.output :deep(code) {
  font-family: ui-monospace, SFMono-Regular, Consolas, monospace;
  font-size: 13px;
}

.output :deep(pre code) {
  background: transparent;
  padding: 0;
}

.output :deep(p code),
.output :deep(li code) {
  background: #e8e8e8;
  padding: 2px 4px;
  border-radius: 3px;
}

.loading {
  color: #666;
  font-size: 13px;
  margin-bottom: 8px;
}
</style>