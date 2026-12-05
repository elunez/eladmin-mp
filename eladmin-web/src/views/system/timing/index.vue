<template>
  <div class="app-container">
    <!--工具栏-->
    <div class="head-container">
      <div v-if="crud.props.searchToggle">
        <!-- 搜索 -->
        <el-input v-model="query.jobName" clearable size="small" placeholder="输入任务名称搜索" style="width: 200px;" class="filter-item" @keyup.enter.native="crud.toQuery" />
        <date-range-picker v-model="query.createTime" class="date-item" />
        <rrOperation />
      </div>
      <crudOperation>
        <!-- 任务日志 -->
        <el-button
          slot="right"
          class="filter-item"
          size="small"
          type="info"
          plain
          icon="el-icon-tickets"
          @click="doLog"
        >日志</el-button>
      </crudOperation>
      <Log ref="log" />
    </div>
    <!--表格渲染-->
    <el-table ref="table" v-loading="crud.loading" :data="crud.data" style="width: 100%;">
      <el-table-column :show-overflow-tooltip="true" prop="id" width="72" label="任务ID" />
      <el-table-column :show-overflow-tooltip="true" prop="jobName" min-width="110" label="任务名称" />
      <el-table-column :show-overflow-tooltip="true" prop="beanName" min-width="100" label="Bean名称" />
      <el-table-column :show-overflow-tooltip="true" prop="methodName" min-width="95" label="执行方法" />
      <el-table-column :show-overflow-tooltip="true" prop="params" min-width="80" label="参数" />
      <el-table-column :show-overflow-tooltip="true" prop="cronExpression" min-width="118" label="Cron表达式" />
      <el-table-column :show-overflow-tooltip="true" prop="isPause" width="84" align="center" label="状态">
        <template slot-scope="scope">
          <el-tag size="small" :type="scope.row.isPause ? 'warning' : 'success'">{{ scope.row.isPause ? '已暂停' : '运行中' }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column :show-overflow-tooltip="true" prop="description" min-width="120" label="描述" />
      <el-table-column :show-overflow-tooltip="true" prop="createTime" width="165" label="创建日期" />
      <el-table-column v-if="checkPer(['admin','timing:edit'])" label="操作" width="90" align="center" fixed="right">
        <template slot-scope="scope">
          <el-button type="text" size="mini" @click="execute(scope.row.id)">执行</el-button>
        </template>
      </el-table-column>
    </el-table>
    <!--分页组件-->
    <pagination />
  </div>
</template>

<script>
import crudJob from '@/api/system/timing'
import Log from './log'
import CRUD, { presenter, header } from '@crud/crud'
import rrOperation from '@crud/RR.operation'
import crudOperation from '@crud/CRUD.operation'
import pagination from '@crud/Pagination'
import DateRangePicker from '@/components/DateRangePicker'

export default {
  name: 'Timing',
  components: { Log, pagination, crudOperation, rrOperation, DateRangePicker },
  cruds() {
    return CRUD({
      title: '定时任务',
      url: 'api/jobs',
      optShow: { add: false, edit: false, del: false, download: true, reset: true }
    })
  },
  mixins: [presenter(), header()],
  methods: {
    // 执行
    execute(id) {
      crudJob.execution(id).then(res => {
        this.crud.notify('执行成功', CRUD.NOTIFICATION_TYPE.SUCCESS)
      }).catch(err => {
        console.log(err.response.data.message)
      })
    },
    // 显示日志
    doLog() {
      this.$refs.log.dialog = true
      this.$refs.log.doInit()
    }
  }
}
</script>
