/*
 *  Copyright 2019-2025 Zheng Jie
 *
 *  Licensed under the Apache License, Version 2.0 (the "License");
 *  you may not use this file except in compliance with the License.
 *  You may obtain a copy of the License at
 *
 *  http://www.apache.org/licenses/LICENSE-2.0
 *
 *  Unless required by applicable law or agreed to in writing, software
 *  distributed under the License is distributed on an "AS IS" BASIS,
 *  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *  See the License for the specific language governing permissions and
 *  limitations under the License.
 */
package vip.eladmin.system.model.query;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
* @author Zheng Jie
* @date 2019-04-10
*/
@Data
public class DictDetailQueryCriteria {

    @Schema(description = "标签")
    private String label;

    @Schema(description = "字典名称")
    private String dictName;

    @Schema(description = "状态")
    private Boolean enabled;

    @Schema(description = "页码", example = "1")
    private Integer page = 1;

    @Schema(description = "每页数据量", example = "10")
    private Integer size = 10;
}
