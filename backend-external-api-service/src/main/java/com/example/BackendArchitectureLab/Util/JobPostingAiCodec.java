package com.example.BackendArchitectureLab.Util;

import com.example.BackendArchitectureLab.Vo.AiJobPostingVo;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;

/**
 * 職缺分析雲端模型共用的提示詞組裝、輸出驗證與 JSON 陣列解析器（消除 Gemini 與 OpenAI 相容供應商重複碼）。
 */
public final class JobPostingAiCodec {

    public static final int MAX_HTML_INPUT_CHARS = 60_000;

    public static final String SYSTEM_INSTRUCTION = """
            你是一個專業的職缺分析助手，請嚴格遵守以下規則：
            1. 只回傳純 JSON 陣列，不可包含 Markdown 程式碼區塊、說明文字或任何前綴後綴。
            2. 每個職缺物件必須包含以下英文欄位：
               - title（職缺名稱）
               - url（職缺網址，無則空字串）
               - description（職缺描述）
               - requirements（需求條件）
               - responsibilities（工作職責）
               - salaryRange（薪資範圍，無則「面議」）
            3. 若完全找不到任何職缺，請回傳 []
            4. 所有欄位內容請以繁體中文填寫。
            5. 範例：[{"title":"軟體工程師","url":"https://...","description":"開發後端服務","requirements":"熟悉Java","responsibilities":"API開發","salaryRange":"面議"}]""";

    public static final String FORMAT_CORRECTION_PROMPT =
            "回傳格式不符。只回傳純 JSON 陣列，每個物件須含 title, url, description, requirements, responsibilities, salaryRange，不可加 Markdown 或說明文字。";

    private JobPostingAiCodec() {
    }

    public static String buildUserPrompt(String companyName, String htmlContent) {
        String safeContent = htmlContent == null ? "" : htmlContent;
        String truncated = safeContent.length() > MAX_HTML_INPUT_CHARS
                ? safeContent.substring(0, MAX_HTML_INPUT_CHARS)
                : safeContent;
        return """
                公司名稱: %s

                HTML 內容:
                %s
                """.formatted(companyName, truncated);
    }

    public static boolean isValidJobList(List<AiJobPostingVo> jobs) {
        if (jobs == null || jobs.isEmpty()) {
            return false;
        }
        for (AiJobPostingVo job : jobs) {
            if (job.getTitle() == null || job.getTitle().isBlank()) {
                return false;
            }
            if (job.getDescription() == null || job.getDescription().isBlank()) {
                return false;
            }
        }
        return true;
    }

    public static List<AiJobPostingVo> parseJobArrayFromText(Gson gson, String text) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        int start = text.indexOf('[');
        int end = text.lastIndexOf(']');
        if (start == -1 || end == -1 || end <= start) {
            return List.of();
        }
        String jsonArray = text.substring(start, end + 1);
        JsonArray jobs = gson.fromJson(jsonArray, JsonArray.class);
        if (jobs == null) {
            return List.of();
        }
        List<AiJobPostingVo> result = new ArrayList<>();
        for (JsonElement jobElement : jobs) {
            JsonObject jobObj = jobElement.getAsJsonObject();
            AiJobPostingVo vo = new AiJobPostingVo();
            vo.setTitle(readField(jobObj, "title"));
            vo.setUrl(readField(jobObj, "url"));
            vo.setDescription(readField(jobObj, "description"));
            vo.setRequirements(readField(jobObj, "requirements"));
            vo.setResponsibilities(readField(jobObj, "responsibilities"));
            vo.setSalaryRange(readField(jobObj, "salaryRange"));
            result.add(vo);
        }
        return result;
    }

    private static String readField(JsonObject obj, String field) {
        JsonElement element = obj.get(field);
        return element != null && !element.isJsonNull() ? element.getAsString() : "";
    }
}
