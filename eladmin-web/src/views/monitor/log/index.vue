<template>
  <div class="app-container">
    <div class="head-container">
      <Search />
      <crudOperation />
    </div>
    <!--表格渲染-->
    <el-table ref="table" v-loading="crud.loading" :data="crud.data" style="width: 100%;" @selection-change="crud.selectionChangeHandler">
      <el-table-column type="expand" width="48">
        <template slot-scope="props">
          <el-form label-position="left" class="demo-table-expand">
            <el-form-item label="请求方法">
              <span>{{ props.row.method }}</span>
            </el-form-item>
          </el-form>
        </template>
      </el-table-column>
      <el-table-column type="index" :index="crud.getRowIndex" label="序号" width="72" />
      <el-table-column :show-overflow-tooltip="true" prop="username" min-width="100" label="用户名" />
      <el-table-column :show-overflow-tooltip="true" prop="requestIp" min-width="125" label="IP（脱敏）" />
      <el-table-column :show-overflow-tooltip="true" prop="address" min-width="120" label="IP来源" />
      <el-table-column :show-overflow-tooltip="true" prop="description" min-width="180" label="描述" />
      <el-table-column :show-overflow-tooltip="true" prop="browser" min-width="175" label="浏览器" />
      <el-table-column prop="time" min-width="135" label="请求耗时" align="center">
        <template slot-scope="scope">
          <el-tag v-if="scope.row.time <= 300" size="small">{{ scope.row.time }}ms</el-tag>
          <el-tag v-else-if="scope.row.time <= 1000" size="small" type="warning">{{ scope.row.time }}ms</el-tag>
          <el-tag v-else size="small" type="danger">{{ scope.row.time }}ms</el-tag>
        </template>
      </el-table-column>
      <el-table-column :show-overflow-tooltip="true" prop="createTime" label="创建日期" width="178" />
    </el-table>
    <!--分页组件-->
    <pagination />
  </div>
</template>

<script>
import Search from './search'
import CRUD, { presenter } from '@crud/crud'
import crudOperation from '@crud/CRUD.operation'
import pagination from '@crud/Pagination'

export default {
  name: 'Log',
  components: { Search, crudOperation, pagination },
  cruds() {
    return CRUD({
      title: '日志',
      url: 'api/logs',
      optShow: { add: false, edit: false, del: false, download: true, reset: true }
    })
  },
  mixins: [presenter()]
}
</script>

<style lang="scss" scoped>
.demo-table-expand {
  padding: 10px 18px;
  background: #f8fafc;
  border-radius: 6px;
  border: 1px solid #eef2f6;

  ::v-deep .el-form-item {
    display: flex;
    align-items: flex-start;
    margin-right: 0;
    margin-bottom: 6px;
    width: 100%;

    &:last-child {
      margin-bottom: 0;
    }
  }

  ::v-deep .el-form-item__label {
    width: 78px;
    flex-shrink: 0;
    line-height: 22px;
    font-size: 12.5px;
    color: #64748b;
    font-weight: 500;
    padding-right: 12px;
  }

  ::v-deep .el-form-item__content {
    flex: 1;
    min-width: 0;
    line-height: 22px;
    font-size: 12.5px;
    color: #334155;
    font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
    word-break: break-all;
  }
}
</style>
