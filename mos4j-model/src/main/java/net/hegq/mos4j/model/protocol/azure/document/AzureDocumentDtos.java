package net.hegq.mos4j.model.protocol.azure.document;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * Azure 文档智能的线格式（DTO 只描述报文，不放逻辑）。
 */
final class AzureDocumentDtos {

    private AzureDocumentDtos() {
    }

    /** 提交请求体（二选一：字节 base64 或远端地址）。 */
    record AnalyzeRequestDto(
            @JsonProperty("base64Source") String base64Source,
            @JsonProperty("urlSource") String urlSource) {
    }

    /** 查询响应体。 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record AnalyzeResponseDto(
            @JsonProperty("status") String status,
            @JsonProperty("percentComplete") Integer percentComplete,
            @JsonProperty("analyzeResult") AnalyzeResultDto analyzeResult,
            @JsonProperty("error") ErrorDto error) {
    }

    /** 解析结果。 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record AnalyzeResultDto(
            @JsonProperty("pages") List<PageDto> pages,
            @JsonProperty("content") String content) {
    }

    /** 一页。 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record PageDto(
            @JsonProperty("pageNumber") Integer pageNumber,
            @JsonProperty("lines") List<LineDto> lines,
            @JsonProperty("tables") List<TableDto> tables) {
    }

    /** 一行。 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record LineDto(@JsonProperty("content") String content) {
    }

    /** 一张表。 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record TableDto(
            @JsonProperty("rowCount") Integer rowCount,
            @JsonProperty("columnCount") Integer columnCount,
            @JsonProperty("cells") List<CellDto> cells) {
    }

    /** 表格单元。 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record CellDto(
            @JsonProperty("rowIndex") Integer rowIndex,
            @JsonProperty("columnIndex") Integer columnIndex,
            @JsonProperty("content") String content) {
    }

    /** 错误。 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record ErrorDto(
            @JsonProperty("code") String code,
            @JsonProperty("message") String message) {
    }
}
