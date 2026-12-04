/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *    http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.apache.dolphinscheduler.plugin.alert.dingtalk;

import org.apache.dolphinscheduler.common.utils.JSONUtils;
import org.apache.dolphinscheduler.plugin.alert.dingtalk.DingTalkMessageFormatter.Outcome;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

public class DingTalkMessageFormatterTest {

    /**
     * the alert of a failed workflow instance, as the master serializes it
     */
    private static final String WORKFLOW_ALERT_CONTENT = workflowAlertContent();

    /**
     * the fields of {@link #WORKFLOW_ALERT_CONTENT} as markdown lines: known keys first in display
     * order, blank values are left out, the status field takes the color of the outcome
     */
    private static final String WORKFLOW_ALERT_MARKDOWN = String.join("\n",
            "- **项目**：data-warehouse",
            "- **工作流**：daily_etl",
            "- **状态**：<font color=\"#FF0000\">FAILURE</font>",
            "- **命令类型**：SCHEDULER",
            "- **开始时间**：2026-12-02 02:00:00",
            "- **结束时间**：2026-12-02 02:05:12",
            "- **运行次数**：1",
            "- **负责人**：admin",
            "- **是否容错**：NO",
            "- **工作流所在节点**：10.0.0.1:5679",
            "- **项目 ID**：1",
            "- **项目编码**：1097758373139456",
            "- **工作流实例 ID**：12",
            "- **工作流定义编码**：1097758373139457");

    /**
     * the same fields as plain text lines, a text message has no markup
     */
    private static final String WORKFLOW_ALERT_TEXT = WORKFLOW_ALERT_MARKDOWN
            .replaceAll("<[^>]+>", "")
            .replace("- **", "")
            .replace("**", "");

    private static String workflowAlertContent() {
        Map<String, Object> workflow = new LinkedHashMap<>();
        workflow.put("projectId", 1);
        workflow.put("projectCode", 1097758373139456L);
        workflow.put("projectName", "data-warehouse");
        workflow.put("owner", "admin");
        workflow.put("workflowInstanceId", 12);
        workflow.put("workflowDefinitionCode", 1097758373139457L);
        workflow.put("workflowInstanceName", "daily_etl");
        workflow.put("commandType", "SCHEDULER");
        workflow.put("workflowExecutionStatus", "FAILURE");
        workflow.put("modifyBy", "");
        workflow.put("recovery", "NO");
        workflow.put("runTimes", 1);
        workflow.put("workflowStartTime", "2026-12-02 02:00:00");
        workflow.put("workflowEndTime", "2026-12-02 02:05:12");
        workflow.put("workflowHost", "10.0.0.1:5679");
        return JSONUtils.toJsonString(Collections.singletonList(workflow));
    }

    /**
     * format the content of an alert whose title tells no outcome
     */
    private static String formatContent(String content, boolean markdown) {
        return formatContent(null, content, markdown);
    }

    private static String formatContent(String title, String content, boolean markdown) {
        List<Map<String, Object>> rows = DingTalkMessageFormatter.parseContent(content);
        return DingTalkMessageFormatter.formatContent(content, rows, markdown,
                DingTalkMessageFormatter.resolveOutcome(title, rows));
    }

    @Test
    public void testParseContent() {
        List<Map<String, Object>> rows = DingTalkMessageFormatter.parseContent(WORKFLOW_ALERT_CONTENT);

        Assertions.assertEquals(1, rows.size());
        Assertions.assertEquals("daily_etl", rows.get(0).get("workflowInstanceName"));
        Assertions.assertEquals(1, rows.get(0).get("runTimes"));

        // a single object is handled as a row of its own
        rows = DingTalkMessageFormatter.parseContent("{\"a\":1}");
        Assertions.assertEquals(1, rows.size());
        Assertions.assertEquals(1, rows.get(0).get("a"));
    }

    @Test
    public void testParseContentNotStructured() {
        for (String content : Arrays.asList(null, "", " ", "plain text", "123", "true", "[]", "[1, 2]",
                "[{\"a\":1}, 2]")) {
            Assertions.assertTrue(DingTalkMessageFormatter.parseContent(content).isEmpty(),
                    "expected no row for: " + content);
        }
    }

    @Test
    public void testFormatContentMarkdown() {
        Assertions.assertEquals(WORKFLOW_ALERT_MARKDOWN, formatContent(WORKFLOW_ALERT_CONTENT, true));
    }

    @Test
    public void testFormatContentText() {
        Assertions.assertEquals(WORKFLOW_ALERT_TEXT, formatContent(WORKFLOW_ALERT_CONTENT, false));
    }

    @Test
    public void testFormatContentColoredByOutcome() {
        // the status fields take the color of the outcome told by the title, the other fields none
        String content = "[{\"workflowInstanceName\":\"daily_etl\",\"workflowExecutionStatus\":\"RUNNING_EXECUTION\","
                + "\"event\":\"TIME_OUT\"}]";

        Assertions.assertEquals("- **工作流**：daily_etl\n"
                + "- **状态**：<font color=\"#FF8C00\">RUNNING_EXECUTION</font>\n"
                + "- **事件**：<font color=\"#FF8C00\">TIME_OUT</font>",
                formatContent("Workflow Timeout Warn", content, true));
        // a text message has no color
        Assertions.assertEquals("工作流：daily_etl\n状态：RUNNING_EXECUTION\n事件：TIME_OUT",
                formatContent("Workflow Timeout Warn", content, false));
    }

    @Test
    public void testFormatContentUnknownKeys() {
        // unknown keys keep their name and follow the known ones, whatever their original order
        Assertions.assertEquals("- **项目**：p\n- **zeta**：1\n- **alpha**：2",
                formatContent("{\"zeta\":1,\"projectName\":\"p\",\"alpha\":2}", true));
    }

    @Test
    public void testFormatContentNestedValue() {
        Assertions.assertEquals("- **a**：{\"b\":1}\n- **c**：[1,2]",
                formatContent("{\"a\":{\"b\":1},\"c\":[1,2]}", true));
    }

    @Test
    public void testFormatContentMultipleRows() {
        String content = "[{\"id\":1},{\"id\":2}]";

        Assertions.assertEquals("**第 1 条**\n- **id**：1\n\n**第 2 条**\n- **id**：2",
                formatContent(content, true));
        Assertions.assertEquals("第 1 条\nid：1\n\n第 2 条\nid：2", formatContent(content, false));
    }

    @Test
    public void testFormatContentKeptAsIs() {
        // a content that has nothing to render is sent unchanged
        for (String content : Arrays.asList("select count(1) from t", "{}", "[{}]", "[{\"a\":null,\"b\":\"\"}]",
                "[{\"a\":null},{\"b\":\"\"}]")) {
            Assertions.assertEquals(content, formatContent(content, true));
            Assertions.assertEquals(content, formatContent(content, false));
        }
    }

    @Test
    public void testResolveOutcome() {
        List<Map<String, Object>> rows = DingTalkMessageFormatter.parseContent(WORKFLOW_ALERT_CONTENT);

        Assertions.assertEquals(Outcome.FAILURE,
                DingTalkMessageFormatter.resolveOutcome("start workflow failed", rows));
        Assertions.assertEquals(Outcome.TIMEOUT,
                DingTalkMessageFormatter.resolveOutcome("Task Timeout Warn", rows));
        // the title wins over the status of the content
        Assertions.assertEquals(Outcome.SUCCESS,
                DingTalkMessageFormatter.resolveOutcome("start workflow success", rows));
        Assertions.assertEquals(Outcome.FAILURE,
                DingTalkMessageFormatter.resolveOutcome("任务执行失败", rows));

        // a title that tells nothing about the outcome falls back to the status of the content
        String title = "orders query result sets";
        Assertions.assertEquals(Outcome.FAILURE, DingTalkMessageFormatter.resolveOutcome(title, rows));
        Assertions.assertEquals(Outcome.SUCCESS, DingTalkMessageFormatter.resolveOutcome(title,
                DingTalkMessageFormatter.parseContent("[{\"taskState\":\"SUCCESS\"}]")));
        Assertions.assertEquals(Outcome.TIMEOUT, DingTalkMessageFormatter.resolveOutcome(title,
                DingTalkMessageFormatter.parseContent("[{\"event\":\"TIME_OUT\"}]")));
        Assertions.assertEquals(Outcome.NOTICE,
                DingTalkMessageFormatter.resolveOutcome(title, Collections.emptyList()));
        // a blank title relies on the content too
        Assertions.assertEquals(Outcome.FAILURE, DingTalkMessageFormatter.resolveOutcome(" ", rows));
        Assertions.assertEquals(Outcome.NOTICE,
                DingTalkMessageFormatter.resolveOutcome(" ", Collections.emptyList()));
    }

    @Test
    public void testDecorate() {
        Assertions.assertEquals("❌ start workflow failed", Outcome.FAILURE.decorate("start workflow failed"));
        Assertions.assertEquals("✅ start workflow success", Outcome.SUCCESS.decorate("start workflow success"));
        Assertions.assertEquals("⏰ Task Timeout Warn", Outcome.TIMEOUT.decorate("Task Timeout Warn"));
        Assertions.assertEquals("🔔 orders query result sets", Outcome.NOTICE.decorate("orders query result sets"));
        Assertions.assertEquals("❌", Outcome.FAILURE.decorate(" "));
    }

    @Test
    public void testColorize() {
        Assertions.assertEquals("<font color=\"#FF0000\">FAILURE</font>", Outcome.FAILURE.colorize("FAILURE"));
        Assertions.assertEquals("<font color=\"#FF8C00\">TIME_OUT</font>", Outcome.TIMEOUT.colorize("TIME_OUT"));
        Assertions.assertEquals("<font color=\"#1AAD19\">SUCCESS</font>", Outcome.SUCCESS.colorize("SUCCESS"));
        // an outcome which cannot be told has no color
        Assertions.assertEquals("title", Outcome.NOTICE.colorize("title"));
    }

}
