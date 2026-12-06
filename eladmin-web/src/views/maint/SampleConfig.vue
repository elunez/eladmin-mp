<template>
  <div>
    <div class="head-container">
      <el-alert
        class="sample-note"
        title="样例仅在本次登录中可见，请填写示例地址和账号。"
        type="info"
        :closable="false"
        show-icon
      />
      <div v-if="crud.props.searchToggle">
        <el-input v-model.trim="query.name" clearable placeholder="搜索样例名称" class="filter-item" style="width: 200px;" @keyup.enter.native="crud.toQuery" />
        <rrOperation />
      </div>
      <crudOperation :permission="permission" />
    </div>
    <el-table ref="table" v-loading="crud.loading" :data="crud.data" empty-text="暂无样例配置" style="width: 100%;">
      <el-table-column type="index" :index="crud.getRowIndex" label="序号" width="72" />
      <el-table-column prop="name" label="名称" min-width="140" />
      <el-table-column prop="location" :label="fields.location" min-width="180" show-overflow-tooltip />
      <el-table-column v-if="fields.port" prop="port" label="端口" width="105" />
      <el-table-column v-if="fields.account" prop="account" :label="fields.account" min-width="130" />
      <el-table-column v-if="checkPer([...permission.edit, ...permission.del])" label="操作" width="150" align="center">
        <template slot-scope="scope">
          <udOperation :data="scope.row" :permission="permission" msg="确定删除这条样例配置吗？" />
        </template>
      </el-table-column>
    </el-table>
    <pagination />
    <el-dialog append-to-body :close-on-click-modal="false" :before-close="crud.cancelCU" :visible.sync="crud.status.cu > 0" :title="crud.status.title" width="min(480px, 94vw)">
      <el-form ref="form" :model="form" :rules="rules" size="small" label-width="88px">
        <el-form-item label="样例名称" prop="name">
          <el-input v-model.trim="form.name" maxlength="100" />
        </el-form-item>
        <el-form-item :label="fields.location" prop="location">
          <el-input v-model.trim="form.location" :placeholder="fields.placeholder" maxlength="255" />
        </el-form-item>
        <el-form-item v-if="fields.port" label="端口" prop="port">
          <el-input-number v-model="form.port" :min="1" :max="65535" controls-position="right" />
        </el-form-item>
        <el-form-item v-if="fields.account" :label="fields.account" prop="account">
          <el-input v-model.trim="form.account" maxlength="64" />
        </el-form-item>
      </el-form>
      <div slot="footer" class="dialog-footer">
        <el-button type="text" @click="crud.cancelCU">取消</el-button>
        <el-button :loading="crud.status.cu === 2" type="primary" @click="crud.submitCU">保存</el-button>
      </div>
    </el-dialog>
  </div>
</template>

<script>
import request from '@/utils/request'
import CRUD, { presenter, header, form } from '@crud/crud'
import rrOperation from '@crud/RR.operation'
import crudOperation from '@crud/CRUD.operation'
import udOperation from '@crud/UD.operation'
import pagination from '@crud/Pagination'

const fieldsByType = {
  app: { title: '应用样例', location: '部署目录', placeholder: '/opt/demo-app', port: true },
  serverDeploy: { title: '服务器样例', location: '主机地址', placeholder: 'server.example', port: true, account: '账号' },
  database: { title: '数据库样例', location: '连接地址', placeholder: 'jdbc:mysql://db.example:3306/demo', account: '用户名' }
}

export default {
  name: 'MaintSampleConfig',
  components: { rrOperation, crudOperation, udOperation, pagination },
  mixins: [presenter(), header(), form({ id: null, name: '', location: '', port: undefined, account: '' })],
  props: {
    type: { type: String, required: true, validator: value => Object.keys(fieldsByType).includes(value) }
  },
  cruds() {
    return CRUD({
      queryOnPresenterCreated: false,
      optShow: { add: true, edit: false, del: false, download: false, reset: true }
    })
  },
  computed: {
    fields() {
      return fieldsByType[this.type]
    },
    permission() {
      return {
        add: ['admin', `${this.type}:add`],
        edit: ['admin', `${this.type}:edit`],
        del: ['admin', `${this.type}:del`]
      }
    },
    rules() {
      return {
        name: [{ required: true, message: '请输入样例名称', trigger: 'blur' }],
        location: [{ required: true, message: `请输入${this.fields.location}`, trigger: 'blur' }],
        port: [{ required: Boolean(this.fields.port), type: 'number', message: '请输入端口', trigger: 'change' }],
        account: [{ required: Boolean(this.fields.account), message: `请输入${this.fields.account}`, trigger: 'blur' }]
      }
    }
  },
  created() {
    const url = `api/maint-samples/${this.type}`
    this.crud.title = this.fields.title
    this.crud.url = url
    this.crud.crudMethod = {
      add: data => request({ url, method: 'post', data }),
      edit: data => request({ url, method: 'put', data }),
      del: ([id]) => request({ url: `${url}/${id}`, method: 'delete' })
    }
    this.crud.toQuery()
  }
}
</script>

<style scoped>
.sample-note {
  margin-bottom: 12px;
}
</style>
