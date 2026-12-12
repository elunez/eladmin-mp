package vip.eladmin.gen.utils;

import vip.eladmin.gen.model.dto.PreviewFileDto;
import vip.eladmin.gen.model.entity.ColumnInfo;
import vip.eladmin.gen.model.entity.GenConfig;
import vip.eladmin.common.exception.BadRequestException;
import org.junit.jupiter.api.Test;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GeneratorTemplateTest {

    @Test
    void rendersDisplayTextInItsOwnOutputContext() {
        GenConfig config = configuration();
        config.setApiAlias("报表 \"引用\" '单引号' </script>");
        config.setAuthor("示例 */ \\u000a");
        ColumnInfo column = primaryColumn("id");
        column.setRemark("编号 \"引用\" & {{示例}}");
        column.setQueryType("=");

        List<PreviewFileDto> rendered = GenUtil.preview(Collections.singletonList(column), config);
        String controller = template(rendered, "Controller");
        String view = template(rendered, "index");

        assertTrue(controller.contains("package vip.eladmin.report.controller;"));
        assertTrue(controller.contains("import vip.eladmin.common.annotation.Log;"));
        assertTrue(controller.contains("报表 \\\"引用\\\""));
        assertTrue(controller.contains("*&#47;"));
        assertTrue(controller.contains("&#92;u000a"));
        assertTrue(view.contains("报表"));
        assertEquals(view.indexOf("</script>"), view.lastIndexOf("</script>"));
        assertTrue(view.contains("v-pre class=\"el-form-item-label\""));
        assertTrue(view.contains("&amp;"));
        assertTrue(view.contains("{{示例}}"));
    }

    @Test
    void rendersBetweenQueryWithDateRangePickerAndSafeMapperXml() {
        ColumnInfo id = primaryColumn("id");
        ColumnInfo title = column("title", "varchar", "标题");
        title.setQueryType("Like");
        ColumnInfo createTime = column("create_time", "datetime", "创建时间");
        createTime.setQueryType("BetWeen");

        List<PreviewFileDto> rendered = GenUtil.preview(Arrays.asList(id, title, createTime), configuration());
        String view = template(rendered, "index");
        String mapperXml = template(rendered, "Mapper.xml");
        String menuSql = template(rendered, "menu.sql");

        assertTrue(view.contains("import DateRangePicker from '@/components/DateRangePicker'"));
        assertTrue(view.contains(":start-placeholder=\"'创建时间开始'\""));
        assertTrue(view.contains(":end-placeholder=\"'创建时间结束'\""));
        assertTrue(mapperXml.contains("criteria.title != null and criteria.title != ''"));
        assertTrue(mapperXml.contains("criteria.createTime != null and criteria.createTime.size() >= 2"));
        assertTrue(menuSql.contains("INSERT INTO `sys_menu`"));
        assertTrue(menuSql.contains("'reportRecord:list'"));
        assertTrue(menuSql.contains("'reportRecord:del'"));
    }

    @Test
    void rejectsAnInvalidColumnIdentifierBeforeRendering() {
        assertThrows(BadRequestException.class,
                () -> GenUtil.preview(Collections.singletonList(primaryColumn("invalid column")), configuration()));
    }

    private static GenConfig configuration() {
        GenConfig config = new GenConfig("report_record");
        config.setModuleName("eladmin-system");
        config.setPack("vip.eladmin.report");
        config.setPath("system/report");
        return config;
    }

    private static ColumnInfo primaryColumn(String name) {
        ColumnInfo column = new ColumnInfo();
        column.setColumnName(name);
        column.setColumnType("bigint");
        column.setKeyType("PRI");
        column.setExtra("auto_increment");
        column.setNotNull(true);
        column.setListShow(true);
        column.setFormShow(true);
        return column;
    }

    private static ColumnInfo column(String name, String type, String remark) {
        ColumnInfo column = new ColumnInfo();
        column.setColumnName(name);
        column.setColumnType(type);
        column.setRemark(remark);
        column.setNotNull(false);
        column.setListShow(true);
        column.setFormShow(true);
        return column;
    }

    private static String template(List<PreviewFileDto> rendered, String name) {
        return rendered.stream().filter(item -> name.equals(item.getName()))
                .map(PreviewFileDto::getContent).findFirst().orElseThrow(AssertionError::new);
    }
}
