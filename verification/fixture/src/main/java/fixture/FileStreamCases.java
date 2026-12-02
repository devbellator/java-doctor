package fixture;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

class FileStreamCases {
    long count(Path path) throws IOException {
        return Files.lines(path).count(); // expect UnclosedFilesStream
    }

    List<Path> list(Path path) throws IOException {
        return Files.list(path).filter(Files::isDirectory).toList(); // expect UnclosedFilesStream
    }

    int totalLength(Path path) throws IOException {
        var lines = Files.lines(path, StandardCharsets.UTF_8); // expect UnclosedFilesStream
        return lines.mapToInt(String::length).sum();
    }

    void discard(Path path) throws IOException {
        Files.walk(path); // expect UnclosedFilesStream
    }

    Optional<Path> find(Path path) throws IOException {
        return Files.find(path, 1, (p, attrs) -> attrs.isRegularFile()).findFirst(); // expect UnclosedFilesStream
    }

    long closeResource(Path path) throws IOException {
        try (var lines = Files.lines(path).filter(s -> !s.isBlank())) {
            return lines.count();
        }
    }

    long closeExisting(Path path) throws IOException {
        var entries = Files.list(path);
        try (entries) {
            return entries.count();
        }
    }

    long closeExplicitly(Path path) throws IOException {
        var tree = Files.walk(path);
        try {
            return tree.count();
        } finally {
            tree.close();
        }
    }

    Stream<String> giveToCaller(Path path) throws IOException {
        return Files.lines(path);
    }

    Stream<Path> giveLocalToCaller(Path path) throws IOException {
        var entries = Files.list(path);
        return entries.filter(Files::isReadable);
    }

    long giveToHelper(Path path) throws IOException {
        return countAndClose(Files.lines(path));
    }

    long countAndClose(Stream<?> stream) {
        try (stream) {
            return stream.count();
        }
    }

    long unrelated(Path path) {
        return OtherFiles.lines(path).count();
    }

    static class OtherFiles {
        static Stream<String> lines(Path path) {
            return Stream.of(path.toString());
        }
    }
}
