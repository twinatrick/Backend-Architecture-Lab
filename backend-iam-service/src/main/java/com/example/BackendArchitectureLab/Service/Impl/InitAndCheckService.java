package com.example.BackendArchitectureLab.Service.Impl;

import com.example.BackendArchitectureLab.Dto.Request.CreateFunctionRequest;
import com.example.BackendArchitectureLab.Dto.Request.CreateRoleRequest;
import com.example.BackendArchitectureLab.Dto.Request.CreateUserRequest;
import com.example.BackendArchitectureLab.Vo.FunctionVo;
import com.example.BackendArchitectureLab.Vo.RoleVo;
import com.example.BackendArchitectureLab.Service.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class InitAndCheckService implements IInitAndCheckService {
    private final IRoleService roleService;
    private final IUserService userService;
    private final IFunctionQueryService functionQueryService;
    private final IFunctionCommandService functionCommandService;

    @Override
    public void initAndCheck() {
        checkRole();

        checkFunctionBindDefaultRole();
    }

    @Override
    public void checkRole() {
        List<RoleVo> roleList = roleService.getRole();
        if (!roleList.isEmpty()) {
            if (roleService.getRoleByName("admin") == null) {
                CreateRoleRequest adminRole = new CreateRoleRequest();
                adminRole.setName("admin");
                roleService.addRole(adminRole);
            }
            if (roleService.getRoleByName("user") == null) {
                CreateRoleRequest userRole = new CreateRoleRequest();
                userRole.setName("user");
                roleService.addRole(userRole);
            }
        } else {
            CreateRoleRequest adminRole = new CreateRoleRequest();
            adminRole.setName("admin");
            roleService.addRole(adminRole);
            CreateRoleRequest userRole = new CreateRoleRequest();
            userRole.setName("user");
            roleService.addRole(userRole);
        }
        var user = userService.getUserByEmail("admin").stream().findFirst().orElseGet(() -> {
            CreateUserRequest newUser = new CreateUserRequest();
            newUser.setEmail("admin");
            newUser.setPassword("admin");
            userService.createUser(newUser);
            return userService.getUserByEmail("admin").getFirst();
        });
        RoleVo role = roleService.getRoleByName("admin");
        if (role != null) {
            roleService.roleBindUser(role.getId().toString(), List.of(user.getId()));
        }
    }

    @Override
    public boolean checkIsExist(String oneLayer, String twoLayer, String threeLayer) {
        return functionQueryService.getFunctionByPath(oneLayer, twoLayer, threeLayer) != null;
    }

    @Override
    public void checkFunctionBindDefaultRole() {
        List<List<String>> allFunctionList = new ArrayList<>();
        List.of(
                // Iam
                List.of("Iam", "User", "View"),
                List.of("Iam", "User", "Create"),
                List.of("Iam", "User", "Edit"),
                List.of("Iam", "Role", "View"),
                List.of("Iam", "Role", "Edit"),
                List.of("Iam", "Function", "View"),
                List.of("Iam", "Function", "Edit"),
                // Competency
                List.of("Competency", "Skill", "View"),
                List.of("Competency", "Skill", "Edit"),
                List.of("Competency", "SkillLevel", "View"),
                List.of("Competency", "SkillLevel", "Edit"),
                List.of("Competency", "PersonalSkill", "Edit"),
                List.of("Competency", "PersonalProject", "View"),
                List.of("Competency", "PersonalProject", "Edit"),
                List.of("Competency", "ProjectManagement", "View"),
                List.of("Competency", "ProjectManagement", "Edit"),
                List.of("Competency", "Project", "View"),
                List.of("Competency", "Project", "Edit"),
                // Job
                List.of("Job", "Company", "View"),
                List.of("Job", "Company", "Edit"),
                List.of("Job", "JobPosting", "View"),
                List.of("Job", "JobPosting", "Edit"),
                List.of("Job", "JobPosting", "Scrape"),
                List.of("Job", "UserJobLink", "View"),
                List.of("Job", "UserJobLink", "Edit"),
                // Alert
                List.of("Alert", "AquarkData", "View"),
                List.of("Alert", "AlertLimit", "View"),
                List.of("Alert", "AlertLimit", "Edit"),
                List.of("Alert", "OperationalIncident", "View"),
                List.of("Alert", "OperationalIncident", "Edit"),
                // ExternalApi
                List.of("ExternalApi", "SpeechToText", "Edit"),
                List.of("ExternalApi", "Ai", "Edit"),
                List.of("ExternalApi", "TtsRefAudio", "Edit"),
                List.of("ExternalApi", "VoiceUpload", "View"),
                List.of("ExternalApi", "VoiceUpload", "Edit"),
                List.of("ExternalApi", "BotConfig", "View"),
                List.of("ExternalApi", "BotConfig", "Edit"),
                List.of("ExternalApi", "Meal", "View"),
                List.of("ExternalApi", "Meal", "Edit"),
                List.of("ExternalApi", "Diary", "View"),
                List.of("ExternalApi", "CatalogCheck", "View"),
                List.of("ExternalApi", "CatalogCheck", "Edit"),
                List.of("ExternalApi", "ApiUsage", "View")
        ).forEach(entry -> allFunctionList.add(new ArrayList<>(entry)));

        for (List<String> functionListStr : allFunctionList) {
            if (!checkIsExist(functionListStr.getFirst(), functionListStr.get(1), functionListStr.get(2))) {
                insertFunctionByList(functionListStr,"");
            }
        }


        List<FunctionVo> functionList = functionQueryService.getFunction();
        RoleVo role = roleService.getRoleByName("admin");
        if (role != null) {
            var parentIds = functionList.stream()
                    .map(FunctionVo::getParent)
                    .filter(p -> p != null && !p.isBlank())
                    .collect(Collectors.toSet());
            List<String> leafFunctionIds = functionList.stream()
                    .map(FunctionVo::getId)
                    .filter(id -> !parentIds.contains(id))
                    .toList();
            roleService.roleBindFunction(role.getId().toString(), leafFunctionIds);
        }
    }
    @Override
    public void insertFunctionByList(List<String> functionList, String parent) {
        if (functionList.isEmpty()) {
            return;
        }
        String normalizedParent = parent != null ? parent : "";
        FunctionVo sameFunction = functionQueryService.getFunctionByNameAndParent(functionList.getFirst(), normalizedParent);
        if (sameFunction != null) {
            insertFunctionByList(functionList.subList(1, functionList.size()), sameFunction.getId());
        } else {
            CreateFunctionRequest request = new CreateFunctionRequest();
            request.setName(functionList.getFirst());
            request.setParent(normalizedParent);
            FunctionVo saved = functionCommandService.addFunction(request);
            insertFunctionByList(functionList.subList(1, functionList.size()), saved.getId());
        }
    }

}
