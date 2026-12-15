<template>
  <div class="navbar">
    <div class="navbar-left">
      <hamburger id="hamburger-container" :is-active="sidebar.opened" class="hamburger-container" @toggle-click="toggleSideBar" />
      <breadcrumb id="breadcrumb-container" class="breadcrumb-container" />
    </div>

    <div class="right-menu">
      <template v-if="device !== 'mobile'">
        <el-tooltip v-if="appVersion" :content="versionTooltip" effect="dark" placement="bottom">
          <a
            v-if="versionUrl"
            :href="versionUrl"
            target="_blank"
            rel="noopener noreferrer"
            class="version-pill is-clickable"
            :class="{ 'is-preview': isPreviewVersion }"
          >{{ appVersion }}</a>
          <span
            v-else
            class="version-pill"
            :class="{ 'is-preview': isPreviewVersion }"
          >{{ appVersion }}</span>
        </el-tooltip>

        <search id="header-search" class="right-menu-item header-search-item" />

        <notice-bell class="right-menu-item hover-effect" />

        <el-tooltip content="项目文档" effect="dark" placement="bottom">
          <Doc class="right-menu-item hover-effect" />
        </el-tooltip>

        <el-tooltip content="全屏缩放" effect="dark" placement="bottom">
          <screenfull id="screenfull" class="right-menu-item hover-effect" />
        </el-tooltip>

        <el-tooltip content="组件尺寸" effect="dark" placement="bottom">
          <size-select id="size-select" class="right-menu-item hover-effect" />
        </el-tooltip>
      </template>

      <el-dropdown class="avatar-container hover-effect" trigger="click">
        <div class="avatar-wrapper">
          <img :src="user.avatarName ? baseApi + '/avatar/' + user.avatarName : Avatar" class="user-avatar">
          <span v-if="device !== 'mobile'" class="user-name">{{ user.nickName || user.username || '管理员' }}</span>
          <el-icon class="avatar-arrow"><ArrowDown /></el-icon>
        </div>
        <template #dropdown>
          <el-dropdown-menu>
            <el-dropdown-item icon="Setting" @click="show = true">
              布局设置
            </el-dropdown-item>
            <el-dropdown-item icon="User" @click="$router.push('/user/center')">
              个人中心
            </el-dropdown-item>
            <el-dropdown-item divided icon="SwitchButton" @click="open">
              退出登录
            </el-dropdown-item>
          </el-dropdown-menu>
        </template>
      </el-dropdown>
    </div>
  </div>
</template>

<script>
import { useAppStore, useUserStore, useApiStore, useSettingsStore } from '@/store'
import Breadcrumb from '@/components/Breadcrumb/index.vue'
import Hamburger from '@/components/Hamburger/index.vue'
import Doc from '@/components/Doc/index.vue'
import Screenfull from '@/components/Screenfull/index.vue'
import SizeSelect from '@/components/SizeSelect/index.vue'
import Search from '@/components/HeaderSearch/index.vue'
import NoticeBell from '@/components/NoticeBell/index.vue'
import Avatar from '@/assets/images/avatar.png'

export default {
  components: {
    Breadcrumb,
    Hamburger,
    Screenfull,
    SizeSelect,
    Search,
    NoticeBell,
    Doc
  },
  data() {
    const rawVersionUrl = (import.meta.env.VUE_APP_VERSION_URL || '').trim()
    return {
      Avatar: Avatar,
      appVersion: (import.meta.env.VUE_APP_VERSION || '').trim(),
      versionUrl: /^https?:\/\//i.test(rawVersionUrl) ? rawVersionUrl : ''
    }
  },
  computed: {
    sidebar() {
      return useAppStore().sidebar
    },
    device() {
      return useAppStore().device
    },
    user() {
      return useUserStore().user
    },
    baseApi() {
      return useApiStore().baseApi
    },
    isPreviewVersion() {
      return /beta|alpha|rc|dev/i.test(this.appVersion)
    },
    versionTooltip() {
      const baseTip = this.isPreviewVersion
        ? `当前为 ${this.appVersion} 开发预览演示版`
        : `当前版本 ${this.appVersion}`
      if (!this.versionUrl) {
        return baseTip
      }
      return this.isPreviewVersion
        ? `${baseTip}，点击前往 GitHub develop 分支`
        : `${baseTip}，点击查看源码`
    },
    show: {
      get() {
        return useSettingsStore().showSettings
      },
      set(val) {
        useSettingsStore().changeSetting({
          key: 'showSettings',
          value: val
        })
      }
    }
  },
  methods: {
    toggleSideBar() {
      useAppStore().toggleSideBar()
    },
    open() {
      this.$confirm('确定注销并退出系统吗？', '提示', {
        confirmButtonText: '确定',
        cancelButtonText: '取消',
        type: 'warning'
      }).then(() => {
        this.logout()
      }).catch(() => {})
    },
    logout() {
      useUserStore().LogOut().catch(() => {}).finally(() => {
        location.reload()
      })
    }
  }
}
</script>

<style lang="scss" scoped>
.navbar {
  height: 50px;
  padding: 0 14px 0 4px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  position: relative;
  background: #ffffff;
  border-bottom: 1px solid #ebeef5;

  .navbar-left {
    display: flex;
    align-items: center;
    height: 100%;
    min-width: 0;
  }

  .hamburger-container {
    display: flex;
    align-items: center;
    justify-content: center;
    height: 100%;
    cursor: pointer;
    transition: background 0.2s ease;
    -webkit-tap-highlight-color: transparent;

    &:hover {
      background: #f5f7fa;
    }
  }

  .breadcrumb-container {
    margin-left: 4px;
  }

  .right-menu {
    display: flex;
    align-items: center;
    gap: 4px;
    height: 100%;

    &:focus {
      outline: none;
    }

    .version-pill {
      display: inline-flex;
      align-items: center;
      height: 22px;
      margin-right: 4px;
      padding: 0 8px;
      border-radius: 999px;
      font-size: 11px;
      font-weight: 600;
      line-height: 1;
      letter-spacing: 0.3px;
      color: var(--theme-color, #1677ff);
      background: var(--theme-color-light, #eff6ff);
      border: 1px solid var(--theme-color-border, #bfdbfe);
      white-space: nowrap;
      user-select: none;
      cursor: default;

      &.is-preview {
        color: #b45309;
        background: #fffbeb;
        border-color: #fde68a;
      }

      &.is-clickable {
        text-decoration: none;
        cursor: pointer;
        transition: background 0.15s ease, border-color 0.15s ease;

        &:hover {
          background: #dbeafe;
          border-color: #93c5fd;
        }

        &.is-preview:hover {
          background: #fef3c7;
          border-color: #fcd34d;
        }
      }
    }

    .right-menu-item {
      display: inline-flex;
      align-items: center;
      justify-content: center;
      min-width: 34px;
      height: 34px;
      padding: 0 6px;
      border-radius: 6px;
      font-size: 16px;
      color: #525c6e;
      line-height: 1;

      :deep(> div),
      :deep(.el-tooltip__trigger) {
        display: inline-flex;
        align-items: center;
        justify-content: center;
        line-height: 1;
      }

      :deep(.svg-icon) {
        display: block;
        width: 16px;
        height: 16px;
        font-size: 16px;
        vertical-align: 0;
      }

      &.header-search-item {
        width: auto;
        padding: 0 6px;
      }

      &.hover-effect {
        cursor: pointer;
        transition: background 0.2s ease, color 0.2s ease;

        &:hover {
          background: #f3f6fa;
          color: #1f2937;
        }
      }
    }

    .avatar-container {
      margin-left: 4px;
      padding: 4px 8px;
      border-radius: 20px;
      cursor: pointer;
      transition: background 0.2s ease;

      &:hover {
        background: #f3f6fa;
      }

      .avatar-wrapper {
        display: flex;
        align-items: center;
        gap: 8px;

        .user-avatar {
          width: 28px;
          height: 28px;
          border-radius: 50%;
          object-fit: cover;
          border: 1px solid #e5e7eb;
        }

        .user-name {
          font-size: 13.5px;
          font-weight: 500;
          color: #374151;
          max-width: 110px;
          overflow: hidden;
          text-overflow: ellipsis;
          white-space: nowrap;
        }

        .avatar-arrow {
          font-size: 12px;
          color: #9ca3af;
        }
      }
    }
  }
}
</style>
