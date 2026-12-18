package io.github.git13166956007.aster.tool;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/** Creates an isolated process for a workspace command. */
public interface WorkspaceSandbox {
    String id();

    Process start(List<String> commandLine, Path workingDirectory) throws IOException;
}
