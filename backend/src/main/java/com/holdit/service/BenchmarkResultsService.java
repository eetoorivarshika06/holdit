package com.holdit.service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.holdit.dto.BenchmarkResultResponse;

@Service
public class BenchmarkResultsService {

	private static final TypeReference<List<BenchmarkResultResponse>> RESULT_LIST = new TypeReference<>() {
	};

	private final ObjectMapper objectMapper;
	private final Path resultsFile;

	public BenchmarkResultsService(
			ObjectMapper objectMapper,
			@Value("${holdit.benchmark.results-file:../docs/benchmark.json}") String resultsFile) {
		this.objectMapper = objectMapper;
		this.resultsFile = Path.of(resultsFile);
	}

	public List<BenchmarkResultResponse> getLatestResults() {
		if (Files.notExists(resultsFile)) {
			return List.of();
		}
		try {
			return objectMapper.readValue(Files.readString(resultsFile), RESULT_LIST);
		} catch (IOException exception) {
			throw new BenchmarkResultsReadException(
					"Could not read benchmark results from " + resultsFile.toAbsolutePath(),
					exception);
		}
	}
}
