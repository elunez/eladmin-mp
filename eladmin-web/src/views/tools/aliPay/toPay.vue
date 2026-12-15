<template>
  <div>
    <el-form ref="form" :model="form" :rules="rules" style="margin-top: 6px;" size="small" label-width="100px">
      <el-form-item label="商品名称" prop="subject">
        <el-input v-model="form.subject" placeholder="例如：测试订单" style="width: 420px; max-width: 100%;" />
      </el-form-item>
      <el-form-item label="商品价格" prop="totalAmount">
        <el-input v-model="form.totalAmount" placeholder="例如：0.01" style="width: 420px; max-width: 100%;" />
        <span style="color: #9ca3af; margin-left: 10px;">测试允许区间 (0, 5000]，最多两位小数</span>
      </el-form-item>
      <el-form-item label="商品描述" prop="body">
        <el-input v-model="form.body" placeholder="请输入商品描述" style="width: 420px; max-width: 100%;" :rows="6" type="textarea" />
      </el-form-item>
      <el-form-item label="">
        <el-button :loading="loading" size="small" type="primary" @click="doSubmit">去支付</el-button>
      </el-form-item>
    </el-form>
  </div>
</template>

<script>
export default {
  name: 'ToPay',
  data() {
    const validateAmount = (rule, value, callback) => {
      const text = value === undefined || value === null ? '' : String(value).trim()
      if (!/^\d+(\.\d{1,2})?$/.test(text)) {
        callback(new Error('请输入合法金额，最多保留两位小数'))
        return
      }
      const num = Number(text)
      if (!Number.isFinite(num) || num <= 0 || num > 5000) {
        callback(new Error('测试金额需大于 0 且不超过 5000'))
        return
      }
      callback()
    }
    return {
      loading: false,
      form: { subject: '', totalAmount: '', body: '' },
      rules: {
        subject: [
          { required: true, message: '商品名称不能为空', trigger: 'blur' }
        ],
        totalAmount: [
          { required: true, message: '商品价格不能为空', trigger: 'blur' },
          { validator: validateAmount, trigger: 'blur' }
        ],
        body: [
          { required: true, message: '商品描述不能为空', trigger: 'blur' }
        ]
      }
    }
  },
  methods: {
    doSubmit() {
      this.$message.warning('演示环境不允许发起支付测试')
    }
  }
}
</script>

<style scoped>
</style>
