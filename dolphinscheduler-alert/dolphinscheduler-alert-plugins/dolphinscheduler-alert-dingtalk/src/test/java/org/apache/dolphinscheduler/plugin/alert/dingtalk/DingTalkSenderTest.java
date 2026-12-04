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

import org.apache.dolphinscheduler.alert.api.AlertResult;
import org.apache.dolphinscheduler.common.utils.JSONUtils;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;

public class DingTalkSenderTest {

    private static final Map<String, String> dingTalkConfig = new HashMap<>();

    private static final String WORKFLOW_ALERT_CONTENT =
            "[{\"projectName\":\"data-warehouse\",\"workflowInstanceName\":\"daily_etl\",\"workflowExecutionStatus\":\"FAILURE\"}]";

    @BeforeEach
    public void initDingTalkConfig() {

        dingTalkConfig.put(DingTalkParamsConstants.NAME_DING_TALK_KEYWORD, "keyword");
        dingTalkConfig.put(DingTalkParamsConstants.NAME_DING_TALK_WEB_HOOK, "url");
        dingTalkConfig.put(DingTalkParamsConstants.NAME_DING_TALK_MSG_TYPE,
                DingTalkParamsConstants.DING_TALK_MSG_TYPE_MARKDOWN);

        dingTalkConfig.put(DingTalkParamsConstants.NAME_DING_TALK_PROXY_ENABLE, "false");
        dingTalkConfig.put(DingTalkParamsConstants.NAME_DING_TALK_PASSWORD, "password");
        dingTalkConfig.put(DingTalkParamsConstants.NAME_DING_TALK_PORT, "9988");
        dingTalkConfig.put(DingTalkParamsConstants.NAME_DING_TALK_USER, "user1,user2");
    }

    @Test
    public void testSend() {
        DingTalkSender dingTalkSender = new DingTalkSender(dingTalkConfig);
        dingTalkSender.sendDingTalkMsg("keyWord+Welcome", StandardCharsets.UTF_8.name());
        dingTalkConfig.put(DingTalkParamsConstants.NAME_DING_TALK_PROXY_ENABLE, "true");
        dingTalkSender = new DingTalkSender(dingTalkConfig);
        AlertResult alertResult = dingTalkSender.sendDingTalkMsg("title", "content test");
        Assertions.assertEquals(false, alertResult.isSuccess());
    }

    @Test
    public void testGenerateMarkdownMsg() {
        Map<String, String> config = new HashMap<>(dingTalkConfig);
        config.put(DingTalkParamsConstants.NAME_DING_TALK_MSG_TYPE,
                DingTalkParamsConstants.DING_TALK_MSG_TYPE_MARKDOWN);
        config.put(DingTalkParamsConstants.NAME_DING_TALK_AT_MOBILES, "13800000000, 13900000000");
        config.put(DingTalkParamsConstants.NAME_DING_TALK_AT_USERIDS, "user1");
        DingTalkSender dingTalkSender = new DingTalkSender(config);

        JsonNode msg = JSONUtils.parseObject(
                dingTalkSender.generateMsgJson("start workflow failed", WORKFLOW_ALERT_CONTENT));

        Assertions.assertEquals("markdown", msg.get("msgtype").asText());
        Assertions.assertEquals("❌ start workflow failed", msg.get("markdown").get("title").asText());
        // the title is repeated at the top of the text, as the one of the message only shows up in
        // the conversation preview
        Assertions.assertEquals("**<font color=\"#FF0000\">❌ start workflow failed</font>**\n"
                + "\n"
                + "- **项目**：data-warehouse\n"
                + "- **工作流**：daily_etl\n"
                + "- **状态**：<font color=\"#FF0000\">FAILURE</font>\n"
                + "\n"
                + "keyword\n"
                + "\n"
                + "@13800000000 @13900000000 @user1", msg.get("markdown").get("text").asText());
        Assertions.assertEquals("13800000000", msg.get("at").get("atMobiles").get(0).asText());
        Assertions.assertEquals("13900000000", msg.get("at").get("atMobiles").get(1).asText());
        Assertions.assertEquals("user1", msg.get("at").get("atDingtalkIds").get(0).asText());
        Assertions.assertFalse(msg.get("at").get("isAtAll").asBoolean());
    }

    @Test
    public void testGenerateTextMsg() {
        Map<String, String> config = new HashMap<>(dingTalkConfig);
        config.put(DingTalkParamsConstants.NAME_DING_TALK_MSG_TYPE,
                DingTalkParamsConstants.DING_TALK_MSG_TYPE_TEXT);
        config.put(DingTalkParamsConstants.NAME_DING_TALK_AT_MOBILES, "13800000000");
        DingTalkSender dingTalkSender = new DingTalkSender(config);

        JsonNode msg = JSONUtils.parseObject(
                dingTalkSender.generateMsgJson("start workflow failed", WORKFLOW_ALERT_CONTENT));

        Assertions.assertEquals("text", msg.get("msgtype").asText());
        Assertions.assertEquals("❌ start workflow failed\n"
                + "\n"
                + "项目：data-warehouse\n"
                + "工作流：daily_etl\n"
                + "状态：FAILURE\n"
                + "\n"
                + "keyword\n"
                + "\n"
                + "@13800000000", msg.get("text").get("content").asText());
    }

    @Test
    public void testGenerateTextMsgOfPlainContent() {
        // the message type defaults to text, and a content which isn't structured is sent as is
        Map<String, String> config = new HashMap<>(dingTalkConfig);
        config.remove(DingTalkParamsConstants.NAME_DING_TALK_MSG_TYPE);
        DingTalkSender dingTalkSender = new DingTalkSender(config);

        JsonNode msg = JSONUtils.parseObject(dingTalkSender.generateMsgJson("title", "content test"));

        Assertions.assertEquals("text", msg.get("msgtype").asText());
        Assertions.assertEquals("🔔 title\n\ncontent test\n\nkeyword", msg.get("text").get("content").asText());
        Assertions.assertEquals(0, msg.get("at").get("atMobiles").size());
        Assertions.assertEquals(0, msg.get("at").get("atDingtalkIds").size());
        Assertions.assertFalse(msg.get("at").get("isAtAll").asBoolean());
    }

    @Test
    public void testGenerateMarkdownMsgOfSuccess() {
        DingTalkSender dingTalkSender = new DingTalkSender(dingTalkConfig);

        JsonNode msg = JSONUtils.parseObject(dingTalkSender.generateMsgJson("start workflow success",
                "[{\"workflowInstanceName\":\"daily_etl\",\"workflowExecutionStatus\":\"SUCCESS\"}]"));

        Assertions.assertEquals("✅ start workflow success", msg.get("markdown").get("title").asText());
        Assertions.assertEquals("**<font color=\"#1AAD19\">✅ start workflow success</font>**\n"
                + "\n"
                + "- **工作流**：daily_etl\n"
                + "- **状态**：<font color=\"#1AAD19\">SUCCESS</font>\n"
                + "\n"
                + "keyword", msg.get("markdown").get("text").asText());
    }

    @Test
    public void testGenerateMarkdownMsgOfNotice() {
        // a content which isn't structured is sent as is, an outcome which cannot be told has no
        // color
        DingTalkSender dingTalkSender = new DingTalkSender(dingTalkConfig);

        JsonNode msg = JSONUtils.parseObject(dingTalkSender.generateMsgJson("title", "content test"));

        Assertions.assertEquals("🔔 title", msg.get("markdown").get("title").asText());
        Assertions.assertEquals("**🔔 title**\n\ncontent test\n\nkeyword",
                msg.get("markdown").get("text").asText());
    }

}
