package vip.eladmin.modules.maint.rest;

import io.swagger.annotations.Api;
import lombok.RequiredArgsConstructor;
import vip.eladmin.modules.maint.service.MaintSampleService;
import vip.eladmin.modules.maint.service.dto.MaintSample;
import vip.eladmin.utils.PageResult;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.parameters.P;
import org.springframework.web.bind.annotation.*;

import javax.validation.Valid;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/maint-samples/{type}")
@Api(tags = "运维：演示样例配置")
public class MaintSampleController {

    private final MaintSampleService sampleService;

    @GetMapping
    @PreAuthorize("@el.check(#type + ':list')")
    public PageResult<MaintSample> query(@P("type") @PathVariable("type") String type, String name, Pageable pageable) {
        return sampleService.query(type, name, pageable);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("@el.check(#type + ':add')")
    public void create(@P("type") @PathVariable("type") String type, @Valid @RequestBody MaintSample sample) {
        sampleService.save(type, sample, true);
    }

    @PutMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("@el.check(#type + ':edit')")
    public void update(@P("type") @PathVariable("type") String type, @Valid @RequestBody MaintSample sample) {
        sampleService.save(type, sample, false);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("@el.check(#type + ':del')")
    public void delete(@P("type") @PathVariable("type") String type, @PathVariable("id") String id) {
        sampleService.delete(type, id);
    }
}
