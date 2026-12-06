<template>
  <div class="app-container">
    <!--工具栏-->
    <div class="head-container">
      <div v-if="crud.props.searchToggle">
        <!-- 搜索 -->
        <el-input v-model="query.blurry" clearable size="small" placeholder="输入搜索内容" style="width: 200px" class="filter-item" @keyup.enter.native="crud.toQuery" />
        <date-range-picker v-model="query.deployDate" class="date-item" />
        <rrOperation />
      </div>
      <crudOperation />
    </div>
    <!--表格渲染-->
    <el-table ref="table" v-loading="crud.loading" :data="crud.data" style="width: 100%">
      <el-table-column type="index" :index="crud.getRowIndex" label="序号" width="72" />
      <el-table-column :show-overflow-tooltip="true" prop="appName" min-width="160" label="应用名称" />
      <el-table-column :show-overflow-tooltip="true" prop="ip" min-width="135" label="部署IP" />
      <el-table-column :show-overflow-tooltip="true" prop="deployUser" min-width="110" label="部署人员" />
      <el-table-column :show-overflow-tooltip="true" prop="deployDate" min-width="175" label="部署时间" />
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
import DateRangePicker from '@/components/DateRangePicker'

export default {
  name: 'DeployHistory',
  components: { pagination, crudOperation, rrOperation, DateRangePicker },
  cruds() {
    return CRUD({
      title: '部署历史',
      url: 'api/deployHistory',
      optShow: { add: false, edit: false, del: false, download: true, reset: true }
    })
  },
  mixins: [presenter(), header()]
}
</script>
