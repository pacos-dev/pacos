package org.pacos.starter;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.pacos.config.process.StarterRecoveryService;
import org.pacos.config.property.PropertyName;
import org.pacos.config.property.WorkingDir;

public class ProcessCreator {
    private ProcessCreator() {
    }

    public static ProcessBuilder build(String javaHome, List<Path> modules, Path jarPath, List<String> args) {
        StringBuilder classpath = new StringBuilder();

        for (Path path : modules) {
            classpath.append(path.toString()).append(",");
        }

        List<String> commands = new ArrayList<>();

        commands.add(javaHome + "/bin/java");
        commands.add("-DworkingDir=" + WorkingDir.load());

        String javaOpts = System.getenv("JAVA_OPTS");
        if (javaOpts != null) {
            String[] optsArray = javaOpts.split("\\s+");
            commands.addAll(Arrays.asList(optsArray));
        }

        String profiles = getProfile(args);
        commands.add("-Dspring.profiles.active=" + (profiles != null ? profiles : "prod"));

        if (!classpath.isEmpty()) {
            commands.add("-Dloader.path=" + classpath);
        }

        List<String> effectiveArguments = moduleSelectionArguments(args);
        for (String arg : effectiveArguments) {
            if (arg.startsWith("-D")) {
                commands.add(arg);
            } else {
                commands.add("-D" + arg);
            }
        }

        String starterJar = System.getProperty(StarterRecoveryService.STARTER_JAR_PROPERTY);
        if (starterJar != null && !starterJar.isBlank()) {
            commands.add("-D" + StarterRecoveryService.STARTER_JAR_PROPERTY + "=" + starterJar);
            commands.add("-D" + StarterRecoveryService.STARTER_PID_PROPERTY + "=" + ProcessHandle.current().pid());
            String encodedArguments = Base64.getUrlEncoder().withoutPadding().encodeToString(
                    String.join(String.valueOf((char) 0), effectiveArguments).getBytes(StandardCharsets.UTF_8));
            commands.add("-D" + StarterRecoveryService.STARTER_ARGS_PROPERTY + "=" + encodedArguments);
        }

        commands.add("-jar");
        commands.add(jarPath.toString());
        commands.add("org.springframework.boot.loader.launch.PropertiesLauncher");

        ProcessBuilder processBuilder = new ProcessBuilder(commands);
        processBuilder.directory(WorkingDir.load().toFile());

        Map<String, String> env = processBuilder.environment();
        env.putAll(System.getenv());
        return processBuilder;
    }

    /** Preserve effective repository selection for the engine and for starter recovery. */
    private static List<String> moduleSelectionArguments(List<String> args) {
        List<String> effective = new ArrayList<>(args);
        for (PropertyName property : List.of(PropertyName.MODULE_LIST_REPO_URL, PropertyName.VERSION)) {
            String name = property.getPropertyName();
            String value = System.getProperty(name);
            if (value != null) {
                effective.removeIf(argument -> argument.startsWith(name + "=")
                        || argument.startsWith("-D" + name + "="));
                effective.add("-D" + name + "=" + value);
            }
        }
        return effective;
    }

    static String getProfile(List<String> args) {
        Optional<String> profile = args.stream().filter(c -> c.startsWith("-Dspring.profiles.active=")).findFirst();
        if (profile.isPresent()) {
            String profileValue = profile.get().substring(25);
            if (!profileValue.isBlank()) {
                return profileValue;
            }
        }
        return null;
    }
}
