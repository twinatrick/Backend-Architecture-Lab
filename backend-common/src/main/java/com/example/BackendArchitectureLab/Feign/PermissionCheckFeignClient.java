package com.example.BackendArchitectureLab.Feign;

import com.example.BackendArchitectureLab.Config.PermissionFeignConfig;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.Set;

@FeignClient(name = "iam-service", contextId = "permissionCheckClient", configuration = PermissionFeignConfig.class)
public interface PermissionCheckFeignClient {

    @PostMapping("/role/inner/validate")
    boolean validatePermission(@RequestParam("email") String email,
                               @RequestParam("one") String one,
                               @RequestParam("two") String two,
                               @RequestParam("three") String three);

    @GetMapping("/role/inner/user-permissions")
    Set<String> getUserPermissions(@RequestParam("email") String email);
}
