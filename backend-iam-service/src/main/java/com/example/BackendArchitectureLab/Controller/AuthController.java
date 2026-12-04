package com.example.BackendArchitectureLab.Controller;

import com.example.BackendArchitectureLab.Annotation.Ignore;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiBody;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiControllerTag;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiOperationAuth;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiOperationBadRequest;
import com.example.BackendArchitectureLab.Dto.Request.LoginRequest;
import com.example.BackendArchitectureLab.Dto.Request.SignupRequest;
import com.example.BackendArchitectureLab.Dto.Request.SuperUserRequest;
import com.example.BackendArchitectureLab.Security.JwtAuthenticationToken;
import com.example.BackendArchitectureLab.Service.IAuthService;
import com.example.BackendArchitectureLab.Vo.Response.Token;
import com.example.BackendArchitectureLab.Vo.ResponseType;
import com.example.BackendArchitectureLab.Vo.UserVo;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.jose4j.lang.JoseException;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;

@RestController
@RequestMapping("/auth")
@RequiredArgsConstructor
@ApiControllerTag(name = "Auth", description = "身分驗證與註冊相關 API")
public class AuthController {

    private final IAuthService authService;

    private final HttpServletResponse httpResponse;

    private final JwtAuthenticationToken jwtUtils;

    @Ignore
    @PostMapping("/signup")
    @ApiOperationBadRequest(summary = "註冊新使用者", description = "建立使用者帳號並回傳 JWT access token。")
    public ResponseType<Token> signup(@ApiBody(description = "使用者註冊資訊") SignupRequest request) throws JoseException {
        UserVo userVo = authService.signup(request);
        String userId = userVo != null ? userVo.getId() : null;

        String token = jwtUtils.generateJWT(request.getEmail(), userId);

        httpResponse.addHeader("Authorization", "Bearer " + token);
        Token res = new Token();
        res.setAccessToken(token);
        return new ResponseType<>(0, res, "使用者註冊成功");
    }

    @Ignore
    @PostMapping("/login")
    @ApiOperationAuth(summary = "使用者登入", description = "驗證使用者憑證並回傳 JWT access token。")
    public ResponseType<Token> login(@ApiBody(description = "使用者登入憑證") LoginRequest request) throws JoseException {
        String userId = authService.authenticateAndResolveUserId(request);
        String token = jwtUtils.generateJWT(request.getEmail(), userId);

        httpResponse.addHeader("Authorization", "Bearer " + token);
        Token res = new Token();
        res.setAccessToken(token);
        return new ResponseType<>(0, res, "登入成功");
    }

    @Ignore
    @PostMapping("/superuser")
    @ApiOperationBadRequest(summary = "建立超級使用者", description = "當提供的金鑰符合設定時建立管理員帳號。")
    public ResponseType<?> createSuperUser(@ApiBody(description = "建立超級使用者請求") SuperUserRequest request) {
        authService.createSuperUser(request);

        String email = (request.getEmail() == null || request.getEmail().isBlank()) ? "admin" : request.getEmail();
        HashMap<String, String> res = new HashMap<>();
        res.put("email", email);
        res.put("password", "admin");
        return new ResponseType<>(0, res, "超級使用者建立成功");
    }
}
