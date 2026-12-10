<script setup>
import { ref, reactive, onMounted } from 'vue'
import { api } from '@/utils/api'

const sessions = ref([])
const total = ref(0)
const pages = ref(0)
const selected = ref(null)
const messages = ref([])
const msgTotal = ref(0)
const error = ref('')
const notice = ref('')
const loading = ref(false)

const query = reactive({ page: 1, size: 10, scene: '', keyword: '' })
const msgQuery = reactive({ page: 1, size: 20 })

async function loadSessions() {
  error.value = ''
  loading.value = true
  try {
    const params = new URLSearchParams({ page: query.page, size: query.size })
    if (query.scene) params.set('scene', query.scene)
    if (query.keyword.trim()) params.set('keyword', query.keyword.trim())
    const data = await api(`/api/sessions?${params}`)
    sessions.value = data.list
    total.value = data.total
    pages.value = data.pages
  } catch (e) {
    error.value = e.message
  } finally {
    loading.value = false
  }
}

function search() {
  query.page = 1
  loadSessions()
}

function turnPage(delta) {
  const next = query.page + delta
  if (next < 1 || (pages.value && next > pages.value)) return
  query.page = next
  loadSessions()
}

async function selectSession(s) {
  selected.value = s
  messages.value = []
  msgQuery.page = 1
  notice.value = ''
  await loadMessages()
}

async function loadMessages() {
  if (!selected.value) return
  try {
    const data = await api(`/api/sessions/${selected.value.id}/messages?page=${msgQuery.page}&size=${msgQuery.size}`)
    messages.value = data.list
    msgTotal.value = data.total
  } catch (e) {
    error.value = e.message
  }
}

async function restore() {
  if (!selected.value) return
  error.value = ''
  try {
    const list = await api(`/api/sessions/${selected.value.id}/restore`, { method: 'POST' })
    notice.value = `已恢复上下文：回灌 ${list.length} 条消息到记忆窗口，可继续追问`
  } catch (e) {
    error.value = e.message
  }
}

async function rename() {
  if (!selected.value) return
  const title = window.prompt('新的会话标题', selected.value.title)
  if (!title || !title.trim()) return
  error.value = ''
  try {
    await api(`/api/sessions/${selected.value.id}`, {
      method: 'PUT',
      body: JSON.stringify({ title: title.trim() }),
    })
    await loadSessions()
    selected.value = { ...selected.value, title: title.trim() }
  } catch (e) {
    error.value = e.message
  }
}

async function removeSession() {
  if (!selected.value) return
  if (!window.confirm(`删除会话「${selected.value.title}」？（逻辑删除，消息归档保留）`)) return
  error.value = ''
  try {
    await api(`/api/sessions/${selected.value.id}`, { method: 'DELETE' })
    selected.value = null
    messages.value = []
    await loadSessions()
  } catch (e) {
    error.value = e.message
  }
}

onMounted(loadSessions)
</script>

<template>
  <div class="page">
    <h2>会话历史</h2>
    <p class="hint">会话与消息已落库 MySQL；「恢复上下文」把最近 10 条回灌进记忆窗口，可继续追问。</p>
    <p v-if="error" class="error">{{ error }}</p>
    <p v-if="notice" class="notice">{{ notice }}</p>

    <div class="layout">
      <section class="list">
        <div class="filters">
          <select v-model="query.scene" @change="search">
            <option value="">全部场景</option>
            <option value="CHAT">流式对话</option>
            <option value="RAG">知识库问答</option>
          </select>
          <input v-model="query.keyword" placeholder="按标题搜索" @keyup.enter="search" />
          <button @click="search">查询</button>
        </div>

        <p v-if="loading" class="hint">加载中…</p>
        <p v-else-if="!sessions.length" class="hint">暂无会话。去「知识库问答」或「流式对话」发起一轮对话即可生成。</p>

        <ul>
          <li v-for="s in sessions" :key="s.id"
              :class="{ active: selected && selected.id === s.id }"
              @click="selectSession(s)">
            <span class="title">{{ s.title }}</span>
            <span class="meta">#{{ s.id }} · {{ s.scene }} · {{ s.createdAt }}</span>
          </li>
        </ul>

        <div class="pager">
          <button :disabled="query.page <= 1" @click="turnPage(-1)">上一页</button>
          <span>{{ query.page }} / {{ pages || 1 }}（共 {{ total }} 条）</span>
          <button :disabled="pages && query.page >= pages" @click="turnPage(1)">下一页</button>
        </div>
      </section>

      <section class="detail">
        <div v-if="!selected" class="hint">左侧选择一个会话查看消息历史。</div>
        <template v-else>
          <div class="detail-head">
            <h3>{{ selected.title }}</h3>
            <div class="actions">
              <button @click="restore">恢复上下文</button>
              <button @click="rename">重命名</button>
              <button class="danger" @click="removeSession">删除</button>
            </div>
          </div>
          <p class="hint">memoryId：{{ selected.memoryId }}　消息 {{ msgTotal }} 条</p>

          <div v-for="m in messages" :key="m.id" class="msg" :class="m.role">
            <div class="msg-head">
              <strong>{{ m.role === 'user' ? '我' : '助手' }}</strong>
              <span class="meta">
                traceId={{ m.traceId || '-' }}
                <template v-if="m.role === 'assistant'">
                  · tokens {{ m.promptTokens }}/{{ m.completionTokens }} · {{ m.elapsedMs }}ms
                </template>
              </span>
            </div>
            <pre class="content">{{ m.content }}</pre>
            <div v-if="m.sources" class="sources">引用：{{ m.sources }}</div>
          </div>

          <div class="pager">
            <button :disabled="msgQuery.page <= 1" @click="msgQuery.page--; loadMessages()">上一页</button>
            <span>第 {{ msgQuery.page }} 页</span>
            <button :disabled="msgQuery.page * msgQuery.size >= msgTotal"
                    @click="msgQuery.page++; loadMessages()">下一页</button>
          </div>
        </template>
      </section>
    </div>
  </div>
</template>

<style scoped>
.page { padding: 20px; }
.hint { color: #6b7280; font-size: 13px; }
.error { color: #b91c1c; background: #fef2f2; padding: 8px 12px; border-radius: 4px; }
.notice { color: #065f46; background: #ecfdf5; padding: 8px 12px; border-radius: 4px; }
.layout { display: grid; grid-template-columns: 340px 1fr; gap: 16px; align-items: start; }
.list, .detail { background: #fff; border: 1px solid #eee; border-radius: 6px; padding: 14px; }
.filters { display: flex; gap: 6px; margin-bottom: 10px; }
.filters input, .filters select { padding: 6px; border: 1px solid #ddd; border-radius: 4px; font-size: 13px; }
.filters input { flex: 1; min-width: 0; }
button { padding: 6px 12px; border: 1px solid #ddd; background: #fff; border-radius: 4px; cursor: pointer; font-size: 13px; }
button:disabled { opacity: .5; cursor: not-allowed; }
button.danger { color: #b91c1c; border-color: #fca5a5; }
ul { list-style: none; padding: 0; margin: 0; }
li { padding: 8px 10px; border: 1px solid #eee; border-radius: 4px; margin-bottom: 6px; cursor: pointer; }
li.active { border-color: #2563eb; background: #eff6ff; }
.title { display: block; font-size: 14px; color: #111827; }
.meta { display: block; font-size: 12px; color: #9ca3af; }
.pager { display: flex; align-items: center; gap: 10px; margin-top: 10px; font-size: 13px; color: #6b7280; }
.detail-head { display: flex; align-items: center; justify-content: space-between; gap: 10px; }
.detail-head h3 { margin: 0; font-size: 16px; }
.actions { display: flex; gap: 6px; }
.msg { border: 1px solid #eee; border-radius: 4px; padding: 10px; margin-bottom: 8px; }
.msg.user { background: #f8fafc; }
.msg.assistant { background: #fff; }
.msg-head { display: flex; justify-content: space-between; gap: 10px; font-size: 13px; }
.content { white-space: pre-wrap; word-break: break-word; font-family: inherit; font-size: 14px; margin: 6px 0 0; }
.sources { font-size: 12px; color: #6b7280; margin-top: 6px; word-break: break-all; }
</style>