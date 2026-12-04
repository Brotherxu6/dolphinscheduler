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

import org.apache.commons.lang3.StringUtils;

import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.fasterxml.jackson.core.type.TypeReference;

/**
 * Renders the alert title and content into the text sent to DingTalk.
 * <p>
 * The content of the built-in alerts is a JSON array whose elements describe the workflow or the
 * task (see {@code WorkflowAlertContent}). Each element is rendered as one labeled line per field:
 * known keys are translated and listed first, the other ones keep their name and follow in their
 * original order. Any other content, e.g. the text given by a custom plugin, is sent as is.
 * <p>
 * The outcome of the alert is told by its title, or by the status fields of its content when the
 * title doesn't tell it. It gives the icon of the title, and the color of the title and of the
 * status fields in a markdown message.
 */
final class DingTalkMessageFormatter {

    /**
     * keys carrying the outcome of the workflow or the task: consulted when the title alone doesn't
     * tell the outcome, and rendered in the color of it
     */
    private static final Set<String> STATUS_KEYS = new HashSet<>(
            Arrays.asList("workflowExecutionStatus", "taskState", "event"));

    private static final String LABEL_VALUE_SEPARATOR = "：";

    /**
     * known content keys in display order, mapped to their label
     */
    private static final Map<String, String> FIELD_LABELS;

    static {
        Map<String, String> labels = new LinkedHashMap<>();
        labels.put("projectName", "项目");
        labels.put("workflowInstanceName", "工作流");
        labels.put("taskName", "任务");
        labels.put("workflowExecutionStatus", "状态");
        labels.put("taskState", "任务状态");
        labels.put("commandType", "命令类型");
        labels.put("taskType", "任务类型");
        labels.put("event", "事件");
        labels.put("warnLevel", "告警级别");
        labels.put("workflowStartTime", "开始时间");
        labels.put("workflowEndTime", "结束时间");
        labels.put("taskStartTime", "任务开始时间");
        labels.put("taskEndTime", "任务结束时间");
        labels.put("runTimes", "运行次数");
        labels.put("retryTimes", "重试次数");
        labels.put("owner", "负责人");
        labels.put("modifyBy", "修改人");
        labels.put("taskPriority", "任务优先级");
        labels.put("recovery", "是否容错");
        labels.put("workflowHost", "工作流所在节点");
        labels.put("taskHost", "任务所在节点");
        labels.put("logPath", "日志路径");
        labels.put("projectId", "项目 ID");
        labels.put("projectCode", "项目编码");
        labels.put("workflowInstanceId", "工作流实例 ID");
        labels.put("workflowDefinitionCode", "工作流定义编码");
        labels.put("taskCode", "任务编码");
        FIELD_LABELS = Collections.unmodifiableMap(labels);
    }

    private DingTalkMessageFormatter() {
        throw new UnsupportedOperationException("This is a utility class and cannot be instantiated");
    }

    /**
     * parse the alert content into its rows
     *
     * @param content alert content
     * @return the objects of the content, given as a JSON array or as a single JSON object; an
     *         empty list when the content is anything else
     */
    @SuppressWarnings("unchecked")
    static List<Map<String, Object>> parseContent(String content) {
        if (StringUtils.isBlank(content) || !JSONUtils.checkJsonValid(content, false)) {
            return Collections.emptyList();
        }
        String trimmed = content.trim();
        try {
            if (trimmed.startsWith("[")) {
                List<Object> items = JSONUtils.parseObject(content, new TypeReference<List<Object>>() {
                });
                if (items == null || items.isEmpty()) {
                    return Collections.emptyList();
                }
                List<Map<String, Object>> rows = new ArrayList<>(items.size());
                for (Object item : items) {
                    if (!(item instanceof Map)) {
                        return Collections.emptyList();
                    }
                    rows.add((Map<String, Object>) item);
                }
                return rows;
            }
            if (trimmed.startsWith("{")) {
                Map<String, Object> row = JSONUtils.parseObject(content, new TypeReference<Map<String, Object>>() {
                });
                return row == null ? Collections.emptyList() : Collections.singletonList(row);
            }
        } catch (IllegalArgumentException e) {
            // the content cannot be read as rows, the caller sends it as is
        }
        return Collections.emptyList();
    }

    /**
     * resolve the outcome of the alert: the one told by the title, or the one told by the status
     * fields of the content when the title doesn't tell any
     *
     * @param title title
     * @param rows rows of the content, as returned by {@link #parseContent(String)}
     * @return outcome
     */
    static Outcome resolveOutcome(String title, List<Map<String, Object>> rows) {
        for (Outcome outcome : Outcome.values()) {
            if (outcome.toldBy(title)) {
                return outcome;
            }
        }
        // the title of a custom alert doesn't necessarily tell the outcome, then look for it in the
        // content
        for (Map<String, Object> row : rows) {
            for (String key : STATUS_KEYS) {
                for (Outcome outcome : Outcome.values()) {
                    if (outcome.toldBy(String.valueOf(row.get(key)))) {
                        return outcome;
                    }
                }
            }
        }
        return Outcome.NOTICE;
    }

    /**
     * render the content as labeled lines, the fields telling the outcome in its color
     *
     * @param content alert content
     * @param rows rows of the content, as returned by {@link #parseContent(String)}
     * @param markdown whether the lines are rendered as markdown list items
     * @param outcome outcome of the alert, as returned by {@link #resolveOutcome}
     * @return the rendered content, or the content as is when it has no row to render
     */
    static String formatContent(String content, List<Map<String, Object>> rows, boolean markdown,
                                Outcome outcome) {
        List<String> blocks = new ArrayList<>(rows.size());
        for (int i = 0; i < rows.size(); i++) {
            String row = formatRow(rows.get(i), markdown, outcome);
            if (row.isEmpty()) {
                continue;
            }
            if (rows.size() > 1) {
                String header = "第 " + (i + 1) + " 条";
                row = (markdown ? "**" + header + "**" : header) + "\n" + row;
            }
            blocks.add(row);
        }
        return blocks.isEmpty() ? content : String.join("\n\n", blocks);
    }

    private static String formatRow(Map<String, Object> row, boolean markdown, Outcome outcome) {
        List<String> lines = new ArrayList<>(row.size());
        for (Map.Entry<String, Object> field : orderFields(row)) {
            String value = formatValue(field.getValue());
            if (StringUtils.isBlank(value)) {
                continue;
            }
            String label = FIELD_LABELS.getOrDefault(field.getKey(), field.getKey());
            if (markdown) {
                // only a markdown message can be colored
                if (STATUS_KEYS.contains(field.getKey())) {
                    value = outcome.colorize(value);
                }
                lines.add("- **" + label + "**" + LABEL_VALUE_SEPARATOR + value);
            } else {
                lines.add(label + LABEL_VALUE_SEPARATOR + value);
            }
        }
        return String.join("\n", lines);
    }

    /**
     * known fields first in display order, then the other ones in their original order
     */
    private static List<Map.Entry<String, Object>> orderFields(Map<String, Object> row) {
        List<Map.Entry<String, Object>> fields = new ArrayList<>(row.size());
        for (String key : FIELD_LABELS.keySet()) {
            if (row.containsKey(key)) {
                fields.add(new AbstractMap.SimpleImmutableEntry<>(key, row.get(key)));
            }
        }
        for (Map.Entry<String, Object> field : row.entrySet()) {
            if (!FIELD_LABELS.containsKey(field.getKey())) {
                fields.add(field);
            }
        }
        return fields;
    }

    private static String formatValue(Object value) {
        if (value instanceof Map || value instanceof List) {
            return JSONUtils.toJsonString(value);
        }
        return value == null ? null : String.valueOf(value);
    }

    /**
     * outcome of the alert, told by its title or by the status fields of its content
     */
    enum Outcome {

        FAILURE("❌", "#FF0000", "fail", "失败"),
        TIMEOUT("⏰", "#FF8C00", "timeout", "time_out", "超时"),
        SUCCESS("✅", "#1AAD19", "success", "成功"),
        NOTICE("🔔", null);

        private final String icon;
        private final String color;
        private final String[] keywords;

        Outcome(String icon, String color, String... keywords) {
            this.icon = icon;
            this.color = color;
            this.keywords = keywords;
        }

        /**
         * @return whether the text tells this outcome
         */
        private boolean toldBy(String text) {
            String lower = StringUtils.lowerCase(text);
            return lower != null && Arrays.stream(keywords).anyMatch(lower::contains);
        }

        /**
         * prefix the title with the icon of the outcome
         *
         * @param title title
         * @return title
         */
        String decorate(String title) {
            return StringUtils.isBlank(title) ? icon : icon + " " + title;
        }

        /**
         * @param text text of a markdown message
         * @return the text in the color of the outcome, as is when the outcome has none
         */
        String colorize(String text) {
            return color == null ? text : "<font color=\"" + color + "\">" + text + "</font>";
        }

    }

}
