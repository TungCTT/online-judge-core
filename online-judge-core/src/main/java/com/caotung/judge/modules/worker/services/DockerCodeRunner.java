package com.caotung.judge.modules.worker.services;

import com.caotung.judge.modules.problems.entity.TestCase;
import com.caotung.judge.modules.worker.dto.ExecutionStatus;
import com.caotung.judge.modules.worker.dto.JudgeRunResult;
import com.caotung.judge.modules.worker.dto.TestRunResult;
import com.github.dockerjava.api.DockerClient;
import com.github.dockerjava.api.async.ResultCallback;
import com.github.dockerjava.api.command.CreateContainerResponse;
import com.github.dockerjava.api.command.ExecCreateCmdResponse;
import com.github.dockerjava.api.model.Bind;
import com.github.dockerjava.api.model.Capability;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Service
@Slf4j
public class DockerCodeRunner implements CodeRunner {
    private static final int DEFAULT_TIME_LIMIT_MS = 1_000;
    private static final int DEFAULT_MEMORY_LIMIT_MB = 256;

    @Value("${docker.host}")
    private String dockerHost;

    @Value("${judge.work-dir}")
    private String judgeWorkDir;

    @Value("${judge.docker-bind-dir}")
    private String judgeDockerBindDir;

    @Value("${judge.image:eclipse-temurin:17-jdk-alpine}")
    private String judgeImage;

    @Value("${judge.compile-timeout-ms:15000}")
    private long compileTimeoutMs;

    @Value("${judge.output-limit-bytes:1048576}")
    private int outputLimitBytes;

    @Override
    public JudgeRunResult run(
            String sourceCode,
            List<TestCase> testCases,
            Integer timeLimitMs,
            Integer memoryLimitMb
    ) {
        String submissionId = UUID.randomUUID().toString();
        Path workPath = Paths.get(judgeWorkDir, submissionId);
        String dockerBindPath = Paths.get(judgeDockerBindDir, submissionId)
                .toString()
                .replace("\\", "/");
        int effectiveTimeLimitMs = positiveOrDefault(timeLimitMs, DEFAULT_TIME_LIMIT_MS);
        int effectiveMemoryLimitMb = positiveOrDefault(memoryLimitMb, DEFAULT_MEMORY_LIMIT_MB);

        createTempFile(workPath, "Main.java", sourceCode);

        DockerClient docker = getDockerClient();
        String containerId = null;

        try {
            containerId = createAndStartContainer(docker, dockerBindPath, effectiveMemoryLimitMb);

            ExecResult compilation = execute(
                    docker,
                    containerId,
                    new String[]{"sh", "-c", "mkdir -p /app/classes && javac -encoding UTF-8 -d /app/classes /app/Main.java"},
                    compileTimeoutMs,
                    null
            );

            if (!compilation.completed()) {
                killContainer(docker, containerId);
                return JudgeRunResult.builder()
                        .compilationSucceeded(false)
                        .compilerOutput("Compilation timed out")
                        .build();
            }

            if (compilation.exitCode() != 0) {
                return JudgeRunResult.builder()
                        .compilationSucceeded(false)
                        .compilerOutput(joinOutput(compilation.stdErr(), compilation.stdOut()))
                        .build();
            }

            execute(
                    docker,
                    containerId,
                    new String[]{"sh", "-c", "chmod -R a-w /app/classes /app/Main.java && chmod -R a+rX /app/classes /app/Main.java"},
                    2_000,
                    null
            );

            List<TestRunResult> results = new ArrayList<>();
            for (int testIndex = 0; testIndex < testCases.size(); testIndex++) {
                TestCase testCase = testCases.get(testIndex);
                int sandboxUid = 10_000 + testIndex;
                String sandboxTempDirectory = "/tmp/test-" + testIndex;
                createTempFile(workPath, "input.txt", testCase.getInputData());

                ExecResult execution = execute(
                        docker,
                        containerId,
                        new String[]{
                                "sh",
                                "-c",
                                "mkdir -m 700 " + sandboxTempDirectory
                                        + " && java -Djava.io.tmpdir=" + sandboxTempDirectory
                                        + " -cp /app/classes Main < /app/input.txt"
                        },
                        effectiveTimeLimitMs,
                        sandboxUid + ":" + sandboxUid
                );

                if (!execution.completed()) {
                    results.add(testResult(testCase, ExecutionStatus.TIME_LIMIT_EXCEEDED, execution));
                    killContainer(docker, containerId);
                    break;
                }

                ExecutionStatus status = execution.exitCode() == 0
                        ? ExecutionStatus.COMPLETED
                        : determineFailureStatus(execution);
                results.add(testResult(testCase, status, execution));
                cleanupTestProcesses(docker, containerId, sandboxUid, sandboxTempDirectory);
            }

            return JudgeRunResult.builder()
                    .compilationSucceeded(true)
                    .compilerOutput("")
                    .testResults(results)
                    .build();
        } catch (Exception e) {
            log.error("Docker judge error", e);
            return JudgeRunResult.builder()
                    .compilationSucceeded(false)
                    .systemError("Judge system error: " + e.getMessage())
                    .build();
        } finally {
            if (containerId != null) {
                removeContainer(docker, containerId);
            }
            closeDockerClient(docker);
            deleteWorkDirectory(workPath);
        }
    }

    private String createAndStartContainer(DockerClient docker, String dockerBindPath, int memoryLimitMb) {
        long memoryLimitBytes = memoryLimitMb * 1024L * 1024L;
        Volume containerVolume = new Volume("/app");
        Bind bind = new Bind(dockerBindPath, containerVolume);
        HostConfig hostConfig = HostConfig.newHostConfig()
                .withBinds(bind)
                .withMemory(memoryLimitBytes)
                .withMemorySwap(memoryLimitBytes)
                .withNanoCPUs(1_000_000_000L)
                .withPidsLimit(64L)
                .withNetworkMode("none")
                .withReadonlyRootfs(true)
                .withTmpFs(Map.of("/tmp", "rw,nosuid,nodev,noexec,mode=1777,size=64m"))
                .withCapDrop(Capability.ALL)
                .withCapAdd(Capability.KILL)
                .withSecurityOpts(List.of("no-new-privileges:true"));

        CreateContainerResponse response = docker.createContainerCmd(judgeImage)
                .withWorkingDir("/app")
                .withHostConfig(hostConfig)
                .withCmd("sh", "-c", "while true; do sleep 3600; done")
                .exec();
        docker.startContainerCmd(response.getId()).exec();
        return response.getId();
    }

    private ExecResult execute(
            DockerClient docker,
            String containerId,
            String[] command,
            long timeoutMs,
            String user
    ) throws InterruptedException {
        var execCreateCommand = docker.execCreateCmd(containerId)
                .withAttachStdout(true)
                .withAttachStderr(true)
                .withCmd(command);
        if (user != null) {
            execCreateCommand.withUser(user);
        }

        ExecCreateCmdResponse exec = execCreateCommand.exec();
        OutputCollector collector = new OutputCollector(outputLimitBytes);
        long startedAt = System.nanoTime();
        boolean completed = docker.execStartCmd(exec.getId())
                .exec(collector)
                .awaitCompletion(timeoutMs, TimeUnit.MILLISECONDS);
        long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt);

        if (!completed) {
            return new ExecResult(false, -1, collector.stdOut(), collector.stdErr(), elapsedMs, collector.limitExceeded());
        }

        Long exitCode = docker.inspectExecCmd(exec.getId()).exec().getExitCodeLong();
        return new ExecResult(
                true,
                exitCode == null ? -1 : exitCode,
                collector.stdOut(),
                collector.stdErr(),
                elapsedMs,
                collector.limitExceeded()
        );
    }

    private ExecutionStatus determineFailureStatus(ExecResult execution) {
        if (execution.exitCode() == 137) {
            return ExecutionStatus.MEMORY_LIMIT_EXCEEDED;
        }
        return ExecutionStatus.RUNTIME_ERROR;
    }

    private void cleanupTestProcesses(
            DockerClient docker,
            String containerId,
            int sandboxUid,
            String sandboxTempDirectory
    ) throws InterruptedException {
        String cleanupCommand = "for status in /proc/[0-9]*/status; do "
                + "[ -r \"$status\" ] || continue; "
                + "uid=$(awk '/^Uid:/{print $2; exit}' \"$status\"); "
                + "if [ \"$uid\" = \"" + sandboxUid + "\" ]; then "
                + "pid=${status#/proc/}; pid=${pid%/status}; kill -9 \"$pid\" 2>/dev/null || true; "
                + "fi; done; rm -rf " + sandboxTempDirectory;
        ExecResult cleanup = execute(
                docker,
                containerId,
                new String[]{"sh", "-c", cleanupCommand},
                2_000,
                null
        );
        if (!cleanup.completed() || cleanup.exitCode() != 0) {
            throw new IllegalStateException("Could not clean test sandbox: " + cleanup.stdErr());
        }
    }

    private TestRunResult testResult(TestCase testCase, ExecutionStatus status, ExecResult execution) {
        String error = execution.stdErr();
        if (execution.outputLimitExceeded()) {
            status = ExecutionStatus.RUNTIME_ERROR;
            error = joinOutput(error, "Output limit exceeded");
        }

        return TestRunResult.builder()
                .testCaseId(testCase.getId())
                .status(status)
                .stdOut(execution.stdOut())
                .stdErr(error)
                .timeMs(execution.timeMs())
                .memoryBytes(0)
                .build();
    }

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

    private int positiveOrDefault(Integer value, int defaultValue) {
        return value != null && value > 0 ? value : defaultValue;
    }

    private String joinOutput(String first, String second) {
        if (first == null || first.isBlank()) {
            return second == null ? "" : second;
        }
        if (second == null || second.isBlank()) {
            return first;
        }
        return first + System.lineSeparator() + second;
    }

    private void createTempFile(Path folderPath, String fileName, String content) {
        try {
            Files.createDirectories(folderPath);
            Files.writeString(folderPath.resolve(fileName), content == null ? "" : content, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("Could not write temp file: " + e.getMessage(), e);
        }
    }

    private void killContainer(DockerClient docker, String containerId) {
        try {
            docker.killContainerCmd(containerId).exec();
        } catch (Exception e) {
            log.debug("Container {} was already stopped", containerId);
        }
    }

    private void removeContainer(DockerClient docker, String containerId) {
        try {
            docker.removeContainerCmd(containerId).withForce(true).exec();
        } catch (Exception e) {
            log.warn("Could not remove judge container {}: {}", containerId, e.getMessage());
        }
    }

    private void closeDockerClient(DockerClient docker) {
        try {
            docker.close();
        } catch (IOException e) {
            log.debug("Could not close Docker client: {}", e.getMessage());
        }
    }

    private void deleteWorkDirectory(Path workPath) {
        try {
            if (!FileSystemUtils.deleteRecursively(workPath)) {
                log.warn("Temp folder {} was not fully deleted", workPath);
            }
        } catch (IOException e) {
            log.error("Could not delete temp folder {}: {}", workPath, e.getMessage());
        }
    }

    private record ExecResult(
            boolean completed,
            long exitCode,
            String stdOut,
            String stdErr,
            long timeMs,
            boolean outputLimitExceeded
    ) {
    }

    private static class OutputCollector extends ResultCallback.Adapter<Frame> {
        private final int outputLimit;
        private final StringBuilder stdOut = new StringBuilder();
        private final StringBuilder stdErr = new StringBuilder();
        private boolean limitExceeded;

        private OutputCollector(int outputLimit) {
            this.outputLimit = outputLimit;
        }

        @Override
        public void onNext(Frame frame) {
            String payload = new String(frame.getPayload(), StandardCharsets.UTF_8);
            switch (frame.getStreamType()) {
                case STDOUT -> append(stdOut, payload);
                case STDERR -> append(stdErr, payload);
                default -> {
                }
            }
        }

        private void append(StringBuilder target, String payload) {
            int remaining = outputLimit - stdOut.length() - stdErr.length();
            if (remaining <= 0) {
                limitExceeded = true;
                return;
            }

            if (payload.length() > remaining) {
                target.append(payload, 0, remaining);
                limitExceeded = true;
                return;
            }
            target.append(payload);
        }

        private String stdOut() {
            return stdOut.toString();
        }

        private String stdErr() {
            return stdErr.toString();
        }

        private boolean limitExceeded() {
            return limitExceeded;
        }
    }
}
