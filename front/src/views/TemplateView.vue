<script setup>
import { ref, reactive, onMounted, computed } from 'vue'
import { api } from '@/utils/api'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const isAdmin = computed(() => auth.user?.role === 'ADMIN')
// Vue 模板里不能嵌套 {{ }}，示例串放脚本里
const braceExample = '{{变量名}}'

const templates = ref([])
const total = ref(0)
const pages = ref(0)
const error = ref('')
const notice = ref('')
const editing = ref(null)
const rendered = ref('')

const query = reactive({ page: 1, size: 10, scene: '', keyword: '' })
const form = reactive({ name: '', scene: 'WORKFLOW', content: '', enabled: true })
const renderValues = ref({})

async function load() {
  error.value = ''
  try {
    const params = new URLSearchParams({ page: query.page, size: query.size })
    if (query.scene) params.set('scene', query.scene)
    if (query.keyword.trim()) params.set('keyword', query.keyword.trim())
    const data = await api(`/api/templates?${params}`)
    templates.value = data.list
    total.value = data.total
    pages.value = data.pages
  } catch (e) {
    error.value = e.message
  }
}

function search() { query.page = 1; load() }
function turnPage(d) {
  const next = query.page + d
  if (next < 1 || (pages.value && next > pages.value)) return
  query.page = next
  load()
}

function startCreate() {
  editing.value = 'new'
  rendered.value = ''
  Object.assign(form, { name: '', scene: 'WORKFLOW', content: '', enabled: true })
}

function startEdit(t) {
  editing.value = t.id
  rendered.value = ''
  Object.assign(form, { name: t.name, scene: t.scene, content: t.content, enabled: t.enabled })
  renderValues.value = Object.fromEntries(t.variables.map(v => [v, '']))
}

function cancel() { editing.value = null; rendered.value = '' }

async function save() {
  error.value = ''
  notice.value = ''
  try {
    const body = JSON.stringify({ ...form })
    if (editing.value === 'new') {
      await api('/api/templates', { method: 'POST', body })
      notice.value = '模板已创建'
    } else {
      await api(`/api/templates/${editing.value}`, { method: 'PUT', body })
      notice.value = '模板已保存（正文变化会自动升版本）'
    }
    editing.value = null
    await load()
  } catch (e) {
    error.value = e.message
  }
}

async function toggle(t) {
  error.value = ''
  try {
    await api(`/api/templates/${t.id}/enabled?enabled=${!t.enabled}`, { method: 'PUT' })
    await load()
  } catch (e) {
    error.value = e.message
  }
}

async function remove(t) {
  if (!window.confirm(`删除模板「${t.name}」？（逻辑删除）`)) return
  error.value = ''
  try {
    await api(`/api/templates/${t.id}`, { method: 'DELETE' })
    if (editing.value === t.id) cancel()
    await load()
  } catch (e) {
    error.value = e.message
  }
}

function openRender(t) {
  startEdit(t)
  renderValues.value = Object.fromEntries(t.variables.map(v => [v, '']))
}

async function doRender() {
  error.value = ''
  try {
    rendered.value = await api(`/api/templates/${editing.value}/render`, {
      method: 'POST',
      body: JSON.stringify(renderValues.value),
    })
  } catch (e) {
    error.value = e.message
    rendered.value = ''
  }
}

onMounted(load)
</script>

<template>
  <div class="page">
    <h2>提示词模板管理</h2>
    <p class="hint">
      变量写成 <code>{{ braceExample }}</code>，保存时自动解析；改正文自动升版本。
      写操作仅管理员可用<span v-if="!isAdmin">（当前账号非管理员，只能查看与渲染预览）</span>。
    </p>
    <p v-if="error" class="error">{{ error }}</p>
    <p v-if="notice" class="notice">{{ notice }}</p>

    <div class="filters">
      <select v-model="query.scene" @change="search">
        <option value="">全部场景</option>
        <option value="CHAT">对话</option>
        <option value="EXTRACT">抽取</option>
        <option value="WORKFLOW">工作流</option>
      </select>
      <input v-model="query.keyword" placeholder="按名称搜索" @keyup.enter="search" />
      <button @click="search">查询</button>
      <button v-if="isAdmin" class="primary" @click="startCreate">新建模板</button>
    </div>

    <table>
      <thead>
        <tr><th>ID</th><th>名称</th><th>场景</th><th>变量</th><th>版本</th><th>状态</th><th>操作</th></tr>
      </thead>
      <tbody>
        <tr v-for="t in templates" :key="t.id">
          <td>{{ t.id }}</td>
          <td>{{ t.name }}</td>
          <td>{{ t.scene }}</td>
          <td class="vars">{{ t.variables.join(', ') || '-' }}</td>
          <td>v{{ t.version }}</td>
          <td :class="t.enabled ? 'on' : 'off'">{{ t.enabled ? '启用' : '停用' }}</td>
          <td class="ops">
            <button @click="openRender(t)">查看/预览</button>
            <button v-if="isAdmin" @click="toggle(t)">{{ t.enabled ? '停用' : '启用' }}</button>
            <button v-if="isAdmin" class="danger" @click="remove(t)">删除</button>
          </td>
        </tr>
        <tr v-if="!templates.length"><td colspan="7" class="hint">暂无模板</td></tr>
      </tbody>
    </table>

    <div class="pager">
      <button :disabled="query.page <= 1" @click="turnPage(-1)">上一页</button>
      <span>{{ query.page }} / {{ pages || 1 }}（共 {{ total }} 条）</span>
      <button :disabled="pages && query.page >= pages" @click="turnPage(1)">下一页</button>
    </div>

    <section v-if="editing" class="editor">
      <h3>{{ editing === 'new' ? '新建模板' : '编辑模板 #' + editing }}</h3>
      <div class="row">
        <input v-model="form.name" placeholder="模板名称" :disabled="!isAdmin" />
        <select v-model="form.scene" :disabled="!isAdmin">
          <option value="CHAT">CHAT</option>
          <option value="EXTRACT">EXTRACT</option>
          <option value="WORKFLOW">WORKFLOW</option>
        </select>
        <label><input type="checkbox" v-model="form.enabled" :disabled="!isAdmin" /> 启用</label>
      </div>
      <textarea v-model="form.content" rows="10" :placeholder="'提示词正文，变量用 ' + braceExample"
                :disabled="!isAdmin"></textarea>

      <template v-if="editing !== 'new'">
        <h4>渲染预览</h4>
        <div v-for="(val, key) in renderValues" :key="key" class="row">
          <label class="var-name">{{ key }}</label>
          <input v-model="renderValues[key]" :placeholder="'填写 ' + key" />
        </div>
        <button @click="doRender">渲染</button>
        <pre v-if="rendered" class="rendered">{{ rendered }}</pre>
      </template>

      <div class="row">
        <button v-if="isAdmin" class="primary" @click="save">保存</button>
        <button @click="cancel">关闭</button>
      </div>
    </section>
  </div>
</template>

<style scoped>
.page { padding: 20px; }
.hint { color: #6b7280; font-size: 13px; }
.error { color: #b91c1c; background: #fef2f2; padding: 8px 12px; border-radius: 4px; }
.notice { color: #065f46; background: #ecfdf5; padding: 8px 12px; border-radius: 4px; }
.filters { display: flex; gap: 8px; margin-bottom: 12px; }
.filters input, .filters select, .row input, .row select {
  padding: 6px; border: 1px solid #ddd; border-radius: 4px; font-size: 13px;
}
button { padding: 6px 12px; border: 1px solid #ddd; background: #fff; border-radius: 4px; cursor: pointer; font-size: 13px; }
button:disabled { opacity: .5; cursor: not-allowed; }
button.primary { background: #2563eb; color: #fff; border-color: #2563eb; }
button.danger { color: #b91c1c; border-color: #fca5a5; }
table { width: 100%; border-collapse: collapse; background: #fff; font-size: 13px; }
th, td { border: 1px solid #eee; padding: 8px; text-align: left; }
th { background: #f9fafb; }
.vars { color: #6b7280; }
.on { color: #065f46; }
.off { color: #9ca3af; }
.ops { display: flex; gap: 6px; }
.pager { display: flex; align-items: center; gap: 10px; margin-top: 10px; font-size: 13px; color: #6b7280; }
.editor { margin-top: 18px; background: #fff; border: 1px solid #eee; border-radius: 6px; padding: 14px; }
.editor h3 { margin: 0 0 10px; font-size: 16px; }
.editor h4 { margin: 14px 0 8px; font-size: 14px; }
.row { display: flex; gap: 8px; align-items: center; margin-bottom: 8px; }
.row input[type=text], .row input:not([type]) { flex: 1; }
.var-name { width: 120px; font-size: 13px; color: #374151; }
textarea { width: 100%; box-sizing: border-box; padding: 8px; border: 1px solid #ddd; border-radius: 4px; font-family: ui-monospace, Consolas, monospace; font-size: 13px; }
.rendered { white-space: pre-wrap; background: #f8fafc; border: 1px solid #eee; padding: 10px; border-radius: 4px; font-size: 13px; }
</style>