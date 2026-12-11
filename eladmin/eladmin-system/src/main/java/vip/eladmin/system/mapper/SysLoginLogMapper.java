package vip.eladmin.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import vip.eladmin.system.model.entity.SysLoginLog;
import vip.eladmin.system.model.query.SysLoginLogQueryCriteria;

import java.util.List;

/**
 * 系统登录日志 Mapper
 */
@Mapper
public interface SysLoginLogMapper extends BaseMapper<SysLoginLog> {

    /**
     * 分页条件查询登录日志
     *
     * @param criteria 查询条件
     * @param page 分页参数
     * @return 登录日志分页结果
     */
    IPage<SysLoginLog> queryAll(@Param("criteria") SysLoginLogQueryCriteria criteria, Page<SysLoginLog> page);

    /**
     * 查询全部匹配的登录日志
     *
     * @param criteria 查询条件
     * @return 登录日志列表
     */
    List<SysLoginLog> queryAll(@Param("criteria") SysLoginLogQueryCriteria criteria);

    /**
     * 清空全部登录日志
     */
    void deleteAll();
}
