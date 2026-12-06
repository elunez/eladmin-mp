<template>
  <div class="app-container">
    <el-tabs v-model="activeTab">
      <el-tab-pane label="现有记录（只读）" name="records">
        <!--工具栏-->
        <div class="head-container">
          <div v-if="crud.props.searchToggle">
            <!-- 搜索 -->
            <el-input v-model="query.blurry" clearable placeholder="输入名称或IP搜索" style="width: 200px" class="filter-item" @keyup.enter.native="crud.toQuery" />
            <date-range-picker v-model="query.createTime" class="date-item" />
            <rrOperation />
          </div>
          <crudOperation />
        </div>
        <!--表格渲染-->
        <el-table ref="table" v-loading="crud.loading" :data="crud.data" style="width: 100%">
          <el-table-column type="index" :index="crud.getRowIndex" label="序号" width="72" />
          <el-table-column :show-overflow-tooltip="true" prop="name" min-width="140" label="名称" />
          <el-table-column :show-overflow-tooltip="true" prop="ip" min-width="140" label="IP" />
          <el-table-column prop="port" min-width="110" label="端口" />
          <el-table-column :show-overflow-tooltip="true" prop="account" min-width="130" label="账号" />
          <el-table-column :show-overflow-tooltip="true" prop="createTime" min-width="175" label="创建日期" />
        </el-table>
        <!--分页组件-->
        <pagination />
      </el-tab-pane>
      <el-tab-pane v-if="checkPer(['admin', 'serverDeploy:list'])" label="样例配置" name="samples" lazy>
        <sample-config type="serverDeploy" />
      </el-tab-pane>
    </el-tabs>
  </div>
</template>

<script>
import CRUD, { presenter, header } from '@crud/crud'
import rrOperation from '@crud/RR.operation'
import crudOperation from '@crud/CRUD.operation'
import pagination from '@crud/Pagination'
import DateRangePicker from '@/components/DateRangePicker'
import SampleConfig from '../SampleConfig'

export default {
  name: 'Server',
  components: { pagination, crudOperation, rrOperation, DateRangePicker, SampleConfig },
  cruds() {
    return CRUD({
      title: '服务器',
      url: 'api/serverDeploy',
      optShow: { add: false, edit: false, del: false, download: true, reset: true }
    })
  },
  mixins: [presenter(), header()],
  data() {
    return { activeTab: 'records' }
  }
}
</script>
