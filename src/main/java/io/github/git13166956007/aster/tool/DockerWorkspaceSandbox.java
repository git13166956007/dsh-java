package io.github.git13166956007.aster.tool;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Runs a command in an ephemeral, network-disabled Docker container. */
public final class DockerWorkspaceSandbox implements WorkspaceSandbox {
    static final String ID = "docker";
    private final String image;
    private final String memory;
    private final double cpus;
    private final boolean readOnlyWorkspace;

    public DockerWorkspaceSandbox(String image, String memory, double cpus, boolean readOnlyWorkspace) {
        if (image == null || image.isBlank()) throw new IllegalArgumentException("sandbox image is required");
        if (memory == null || !memory.matches("[1-9][0-9]*[kmgKMG]")) {
            throw new IllegalArgumentException("sandbox memory must match [1-9][0-9]*[kmgKMG]");
        }
        if (!Double.isFinite(cpus) || cpus < 0.1 || cpus > 32) {
            throw new IllegalArgumentException("sandbox cpus must be between 0.1 and 32");
        }
        this.image = image.trim();
        this.memory = memory;
        this.cpus = cpus;
        this.readOnlyWorkspace = readOnlyWorkspace;
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public Process start(List<String> commandLine, Path workingDirectory) throws IOException {
        List<String> dockerCommand = buildCommand(commandLine, workingDirectory);
        return new ProcessBuilder(dockerCommand).redirectErrorStream(true).start();
    }

    List<String> buildCommand(List<String> commandLine, Path workingDirectory) {
        List<String> dockerCommand = new ArrayList<String>();
        dockerCommand.add("docker");
        dockerCommand.add("run");
        dockerCommand.add("--rm");
        dockerCommand.add("--network=none");
        dockerCommand.add("--security-opt=no-new-privileges");
        dockerCommand.add("--memory=" + memory);
        dockerCommand.add("--cpus=" + cpus);
        dockerCommand.add("--volume=" + workingDirectory.toAbsolutePath().normalize() + ":/workspace"
                + (readOnlyWorkspace ? ":ro" : ""));
        dockerCommand.add("--workdir=/workspace");
        dockerCommand.add(image);
        dockerCommand.addAll(commandLine);
        return dockerCommand;
    }
}
