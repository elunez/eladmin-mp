<template>
  <div class="app-container">
    <div class="head-container">
      <div v-if="crud.props.searchToggle">
        <el-input v-model="query.username" clearable size="small" placeholder="输入用户名称查询" style="width: 200px;" class="filter-item" @keyup.enter="crud.toQuery" />
        <rrOperation />
      </div>
      <crudOperation />
    </div>
    <!--表格渲染-->
    <el-table ref="table" v-loading="crud.loading" :data="crud.data" style="width: 100%;">
      <el-table-column type="index" :index="crud.getRowIndex" label="序号" width="72" />
      <el-table-column :show-overflow-tooltip="true" prop="sessionId" :formatter="formatSessionId" min-width="180" label="会话编号" />
      <el-table-column :show-overflow-tooltip="true" prop="userName" width="90" label="用户名" />
      <el-table-column :show-overflow-tooltip="true" prop="nickName" width="90" label="用户昵称" />
      <el-table-column :show-overflow-tooltip="true" prop="dept" min-width="80" label="部门" />
      <el-table-column :show-overflow-tooltip="true" prop="ip" width="130" label="登录 IP（脱敏）" />
      <el-table-column :show-overflow-tooltip="true" prop="address" min-width="80" label="登录地点" />
      <el-table-column :show-overflow-tooltip="true" prop="browser" width="185" label="浏览器" />
      <el-table-column :show-overflow-tooltip="true" prop="loginTime" width="165" label="登录时间" />
    </el-table>
    <!--分页组件-->
    <pagination />
  </div>
</template>

<script>
import CRUD, { presenter, header } from '@crud/crud'
import rrOperation from '@crud/RR.operation'
import crudOperation from '@crud/CRUD.operation'
import pagination from '@crud/Pagination'

export default {
  name: 'OnlineUser',
  components: { pagination, crudOperation, rrOperation },
  cruds() {
    return CRUD({
      url: 'auth/online',
      title: '在线用户',
      optShow: { add: false, edit: false, del: false, download: true, reset: true }
    })
  },
  mixins: [presenter(), header()],
  methods: {
    formatSessionId(row) {
      const sessionId = row && row.sessionId
      if (!sessionId) {
        return ''
      }
      const idx = sessionId.lastIndexOf(':')
      return idx >= 0 ? sessionId.slice(idx + 1) : sessionId
    }
  }
}
</script>
