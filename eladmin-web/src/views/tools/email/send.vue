<template>
  <div>
    <el-form ref="form" :model="form" :rules="rules" style="margin-top: 6px;" size="small" label-width="100px">
      <el-form-item label="邮件标题" prop="subject">
        <el-input v-model="form.subject" style="width: 560px; max-width: 100%;" placeholder="请输入邮件标题，标题不能为空" />
      </el-form-item>
      <el-form-item label="收件地址" prop="tos">
        <el-input v-model="form.tos" style="width: 560px; max-width: 100%;" placeholder="请输入收件地址，多个地址可用逗号或分号隔开" />
      </el-form-item>
      <el-form-item label="邮件内容" prop="content">
        <div class="editor">
          <wang-editor v-model="form.content" :editor-height="360" />
        </div>
      </el-form-item>
      <el-form-item label="">
        <el-button :loading="loading" size="small" type="primary" @click="doSubmit">发送邮件</el-button>
      </el-form-item>
    </el-form>
  </div>
</template>

<script>
import WangEditor from '@/components/WangEditor/index'
import { validEmail } from '@/utils/validate'

/**
 * 解析并去重收件人邮箱列表（支持逗号/分号分隔）
 */
function parseRecipients(raw) {
  if (!raw) {
    return []
  }
  const items = String(raw)
    .split(/[,，;；]+/)
    .map(item => item.trim())
    .filter(Boolean)
  return Array.from(new Set(items))
}

/**
 * 判断富文本内容是否包含实际文本或图片等可见内容
 */
function hasEditorContent(html) {
  if (!html) {
    return false
  }
  if (/<img\b/i.test(html)) {
    return true
  }
  const text = String(html)
    .replace(/<[^>]*>/g, '')
    .replace(/&nbsp;/gi, ' ')
    .trim()
  return text.length > 0
}

export default {
  name: 'Send',
  components: { WangEditor },
  data() {
    const validateRecipients = (rule, value, callback) => {
      const recipients = parseRecipients(value)
      if (recipients.length === 0) {
        callback(new Error('收件人不能为空'))
        return
      }
      const invalid = recipients.find(email => !validEmail(email))
      if (invalid) {
        callback(new Error('收件人邮箱格式不正确：' + invalid))
        return
      }
      callback()
    }
    const validateContent = (rule, value, callback) => {
      if (!hasEditorContent(value)) {
        callback(new Error('邮件内容不能为空'))
        return
      }
      callback()
    }
    return {
      loading: false,
      form: { subject: '', tos: '', content: '' },
      rules: {
        subject: [
          { required: true, message: '标题不能为空', trigger: 'blur' }
        ],
        tos: [
          { validator: validateRecipients, trigger: 'blur' }
        ],
        content: [
          { validator: validateContent, trigger: 'change' }
        ]
      }
    }
  },
  methods: {
    doSubmit() {
      this.$message.warning('演示环境不允许发送测试邮件')
    }
  }
}
</script>

<style scoped>
  .editor {
    text-align: left;
    width: 730px;
    max-width: 100%;
  }
</style>
