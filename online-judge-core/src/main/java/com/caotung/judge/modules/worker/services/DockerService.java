package com.caotung.judge.modules.worker.services;

import com.caotung.judge.modules.worker.dto.RunResultDTO;
import com.github.dockerjava.api.DockerClient;
import com.github.dockerjava.api.async.ResultCallback;
import com.github.dockerjava.api.command.CreateContainerResponse;
import com.github.dockerjava.api.model.Bind;
import com.github.dockerjava.api.model.Frame;
import com.github.dockerjava.api.model.HostConfig;
import com.github.dockerjava.api.model.Volume;
import com.github.dockerjava.core.DefaultDockerClientConfig;
import com.github.dockerjava.core.DockerClientImpl;
import com.github.dockerjava.httpclient5.ApacheDockerHttpClient;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.FileSystemUtils;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Service
@Slf4j
public class DockerService {
    @Value("${docker.host}")
    private String dockerHost;

    @Value("${judge.work-dir}")
    private String judgeWorkDir;

    @Value("${judge.docker-bind-dir}")
    private String judgeDockerBindDir;

    private DockerClient getDockerClient() {
        DefaultDockerClientConfig config = DefaultDockerClientConfig.createDefaultConfigBuilder()
                .withDockerHost(dockerHost)
                .build();
        ApacheDockerHttpClient httpClient = new ApacheDockerHttpClient.Builder()
                .dockerHost(config.getDockerHost())
                .sslConfig(config.getSSLConfig())
                .build();
        return DockerClientImpl.getInstance(config, httpClient);
    }

    public RunResultDTO runCode(String sourceCode, String inputData) {
        String submissionId = UUID.randomUUID().toString();
        Path workPath = Paths.get(judgeWorkDir, submissionId);
        String dockerBindPath = Paths.get(judgeDockerBindDir, submissionId).toString().replace("\\", "/");

        createTempFile(workPath, "Main.java", sourceCode);
        createTempFile(workPath, "input.txt", inputData);

        DockerClient docker = getDockerClient();
        String containerId = null;
        final int timeoutSeconds = 5;

        try {
            Volume containerVolume = new Volume("/app");
            Bind bind = new Bind(dockerBindPath, containerVolume);
            HostConfig hostConfig = HostConfig.newHostConfig()
                    .withBinds(bind)
                    .withMemory(512 * 1024 * 1024L)
                    .withCpuCount(1L)
                    .withNetworkMode("none");

            String command = "javac Main.java && java Main < input.txt";

            CreateContainerResponse containerResponse = docker.createContainerCmd("eclipse-temurin:17-jdk-alpine")
                    .withWorkingDir("/app")
                    .withHostConfig(hostConfig)
                    .withCmd("sh", "-c", command)
                    .withAttachStdout(true)
                    .withAttachStderr(true)
                    .exec();

            containerId = containerResponse.getId();

            StringBuilder outputBuffer = new StringBuilder();
            StringBuilder errorBuffer = new StringBuilder();

            long startTime = System.currentTimeMillis();
            docker.startContainerCmd(containerId).exec();

            boolean completedInsideTimeout = docker.logContainerCmd(containerId)
                    .withStdOut(true)
                    .withStdErr(true)
                    .withFollowStream(true)
                    .exec(new ResultCallback.Adapter<Frame>() {
                        @Override
                        public void onNext(Frame item) {
                            String payload = new String(item.getPayload(), StandardCharsets.UTF_8);
                            switch (item.getStreamType()) {
                                case STDOUT -> outputBuffer.append(payload);
                                case STDERR -> errorBuffer.append(payload);
                                default -> {
                                }
                            }
                        }
                    }).awaitCompletion(timeoutSeconds, TimeUnit.SECONDS);

            long endTime = System.currentTimeMillis();
            long executionTime = endTime - startTime;

            if (!completedInsideTimeout) {
                errorBuffer.setLength(0);
                errorBuffer.append("TLE");

                try {
                    docker.killContainerCmd(containerId).exec();
                } catch (Exception e) {
                    log.debug("Container already stopped");
                }
                executionTime = Math.min(timeoutSeconds * 1000L, executionTime);
            }

            return RunResultDTO.builder()
                    .timeMs(executionTime)
                    .stdOut(outputBuffer.toString())
                    .stdErr(errorBuffer.toString())
                    .build();

        } catch (Exception e) {
            log.error("Docker judge error: ", e);
            return RunResultDTO.builder()
                    .stdErr("Judge system error: " + e.getMessage())
                    .timeMs(0)
                    .memoryBytes(0)
                    .stdOut("")
                    .build();
        } finally {
            if (containerId != null) {
                try {
                    docker.removeContainerCmd(containerId).withForce(true).exec();
                } catch (Exception ignored) {
                }
            }
            try {
                boolean success = FileSystemUtils.deleteRecursively(workPath);
                if (!success) {
                    log.warn("Temp folder {} was not fully deleted", workPath);
                }
            } catch (IOException e) {
                log.error("Could not delete temp folder: {}", e.getMessage());
            }
        }
    }

    private void createTempFile(Path folderPath, String fileName, String content) {
        try {
            if (!Files.exists(folderPath)) {
                Files.createDirectories(folderPath);
            }
            Files.writeString(folderPath.resolve(fileName), content, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new RuntimeException("Could not write temp file: " + e.getMessage());
        }
    }
}
