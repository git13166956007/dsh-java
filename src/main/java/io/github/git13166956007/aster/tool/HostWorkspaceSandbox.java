package io.github.git13166956007.aster.tool;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/** Direct execution on the host. Kept for development and trusted configurations. */
public final class HostWorkspaceSandbox implements WorkspaceSandbox {
    static final String ID = "host";

    @Override
    public String id() {
        return ID;
    }

    @Override
    public Process start(List<String> commandLine, Path workingDirectory) throws IOException {
        return new ProcessBuilder(commandLine).directory(workingDirectory.toFile()).redirectErrorStream(true).start();
    }
}
