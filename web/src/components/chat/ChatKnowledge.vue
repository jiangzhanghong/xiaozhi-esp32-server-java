<script setup lang="ts">
import { ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { BookOutlined } from '@ant-design/icons-vue'
import { useRequest } from '@/composables/useRequest'
import { useConfirm } from '@/composables/useConfirm'
import { useUserStore } from '@/store/user'
import {
  addDocument, deleteDocument, forgetFact, listDocuments, listFacts,
  type ChatDocument, type ChatFact,
} from '@/services/chatKnowledge'

const props = defineProps<{ roleId: number }>()
const { t } = useI18n()
const { execute, executeOk, loading } = useRequest()
const { confirmDelete } = useConfirm()
const user = useUserStore()
const open = ref(false)
const picker = ref<HTMLInputElement>()
const documents = ref<ChatDocument[]>([])
const facts = ref<ChatFact[]>([])
const more = ref(false)

async function loadFacts(before?: string) {
  const data = await execute(() => listFacts(props.roleId, before))
  if (data) {
    facts.value = before ? [...facts.value, ...data] : data
    more.value = data.length === 100
  }
}

async function loadDocuments() {
  documents.value = await execute(() => listDocuments(props.roleId)) ?? []
}

function show() {
  open.value = true
  facts.value = []
  more.value = false
  documents.value = []
  void loadDocuments()
  void loadFacts()
}

async function upload(event: Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  if (file && await executeOk(() => addDocument(props.roleId, file))) {
    await loadDocuments()
  }
}

function removeDocument(id: string) {
  confirmDelete(async () => {
    if (await executeOk(() => deleteDocument(props.roleId, id))) {
      documents.value = documents.value.filter(doc => doc.documentId !== id)
    }
  })
}

function forget(id: string) {
  confirmDelete(async () => {
    if (await executeOk(() => forgetFact(props.roleId, id))) {
      facts.value = facts.value.filter(fact => fact.messageId !== id)
    }
  }, { title: t('chat.forget'), content: t('chat.rememberHint') })
}
</script>

<template>
  <a-button type="text" :title="t('chat.knowledge')" :aria-label="t('chat.knowledge')" @click="show">
    <template #icon><BookOutlined /></template>
  </a-button>
  <a-drawer v-model:open="open" :title="t('chat.knowledge')" :width="440">
    <a-spin :spinning="loading">
      <a-alert :message="t('chat.referencePrivacy')" type="info" show-icon />
      <h3>{{ t('chat.documents') }}</h3>
      <p>{{ t('chat.documentLimits') }}</p>
      <template v-if="user.hasPermission('system:chat:api:stream')">
        <input ref="picker" type="file" hidden accept=".pdf,.docx,.txt,.md,.csv" @change="upload" />
        <a-button :disabled="loading || documents.length >= 16" @click="picker?.click()">
          {{ t('chat.importDocument') }}
        </a-button>
      </template>
      <a-flex v-for="doc in documents" :key="doc.documentId" class="entry" justify="space-between" align="center">
        <span>{{ doc.name }}</span>
        <a-button type="link" danger @click="removeDocument(doc.documentId)">{{ t('common.delete') }}</a-button>
      </a-flex>
      <h3>{{ t('chat.facts') }}</h3>
      <p>{{ t('chat.rememberHint') }}</p>
      <a-flex v-for="fact in facts" :key="fact.messageId" class="entry" justify="space-between" align="center">
        <div>
          {{ fact.text }}
          <div v-if="fact.edge">
            {{ fact.edge.from }} → {{ fact.edge.relation }} → {{ fact.edge.to }}
          </div>
        </div>
        <a-button type="link" @click="forget(fact.messageId)">{{ t('chat.forget') }}</a-button>
      </a-flex>
      <a-button v-if="more" type="link" @click="loadFacts(facts[facts.length - 1]?.messageId)">
        {{ t('chat.loadEarlier') }}
      </a-button>
    </a-spin>
  </a-drawer>
</template>

<style scoped>
h3 {
  margin-top: 24px;
}
.entry {
  overflow-wrap: anywhere;
  padding: 8px 0;
  border-bottom: 1px solid var(--ant-color-border-secondary);
}
</style>
