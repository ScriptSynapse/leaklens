package com.leaklens.scanner;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

import com.leaklens.exception.InvalidDirectoryException;
import com.leaklens.exception.ScanCancelledException;
import com.leaklens.exception.ScanFailedException;
import com.leaklens.model.DiscoveryResult;
import com.leaklens.model.SkipReason;
import com.leaklens.model.SkippedPath;
import com.leaklens.model.SourceFile;
import com.leaklens.util.FileTypes;

/**
 * Finds the files in a project folder that are safe and useful to scan.
 *
 * <p>The search never leaves the selected folder, because links are reported but not
 * followed. One unreadable file or subfolder does not stop the search.
 */
public class FileDiscoveryEngine {

    private final ScanOptions options;
    private final PathExclusions exclusions;
    private final List<FileRule> rules;
    private final DirectoryValidator validator = new DirectoryValidator();

    public FileDiscoveryEngine(ScanOptions options) {
        this(options, PathExclusions.NONE);
    }

    public FileDiscoveryEngine(ScanOptions options, PathExclusions exclusions) {
        // Cheapest first: only files that pass the first two rules are opened by the third.
        this(options, exclusions, List.of(
                new SupportedTypeRule(options),
                new FileSizeRule(options.maxFileSizeBytes()),
                new BinaryContentRule()));
    }

    /** Lets tests supply their own rules. */
    FileDiscoveryEngine(ScanOptions options, List<FileRule> rules) {
        this(options, PathExclusions.NONE, rules);
    }

    private FileDiscoveryEngine(ScanOptions options, PathExclusions exclusions,
            List<FileRule> rules) {
        this.options = options;
        this.exclusions = exclusions;
        this.rules = List.copyOf(rules);
    }

    /**
     * Searches a folder and its subfolders. Interrupting the current thread cancels the search.
     *
     * @throws InvalidDirectoryException if the folder cannot be scanned
     * @throws ScanCancelledException    if the thread was interrupted
     * @throws ScanFailedException       if the search could not be completed
     */
    public DiscoveryResult discover(Path directory, DiscoveryListener listener)
            throws InvalidDirectoryException, ScanCancelledException, ScanFailedException {
        Path root = validator.validate(directory);
        DiscoveryVisitor visitor = new DiscoveryVisitor(root, listener);
        try {
            // Without the FOLLOW_LINKS option, walkFileTree does not follow symbolic links.
            Files.walkFileTree(root, visitor);
        } catch (IOException e) {
            throw new ScanFailedException("The folder could not be searched: " + root, e);
        }
        if (visitor.cancelled) {
            throw new ScanCancelledException();
        }
        // Each file system lists a folder in its own order, but the same project should always
        // give the same report.
        visitor.files.sort(Comparator.comparing(SourceFile::relativePath));
        visitor.skipped.sort(Comparator.comparing(SkippedPath::relativePath));
        return new DiscoveryResult(root, visitor.files, visitor.skipped);
    }

    /** Receives a call from Java for each file and folder. Used for a single search. */
    private final class DiscoveryVisitor extends SimpleFileVisitor<Path> {

        private final Path root;
        private final DiscoveryListener listener;
        private final List<SourceFile> files = new ArrayList<>();
        private final List<SkippedPath> skipped = new ArrayList<>();
        private int filesExamined;
        private boolean cancelled;

        private DiscoveryVisitor(Path root, DiscoveryListener listener) {
            this.root = root;
            this.listener = listener;
        }

        @Override
        public FileVisitResult preVisitDirectory(Path directory, BasicFileAttributes attributes) {
            // The selected folder is always searched, even if it is named "build".
            if (directory.equals(root)) {
                return continueUnlessCancelled();
            }
            if (options.excludesDirectory(directory.getFileName().toString())) {
                return skipDirectory(directory, SkipReason.EXCLUDED_DIRECTORY);
            }
            if (exclusions.matchesFolder(relative(directory))) {
                return skipDirectory(directory, SkipReason.EXCLUDED_PATH);
            }
            try {
                if (isJunction(directory, attributes)) {
                    return skipDirectory(directory, SkipReason.LINK);
                }
            } catch (IOException e) {
                return skipDirectory(directory, SkipReason.UNREADABLE);
            }
            return continueUnlessCancelled();
        }

        @Override
        public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) {
            Optional<SkipReason> reason = findSkipReason(file, attributes);
            if (reason.isPresent()) {
                skip(file, reason.get());
            } else {
                files.add(new SourceFile(file, relative(file), FileTypes.extensionOf(file),
                        attributes.size()));
            }
            reportProgress(file);
            return continueUnlessCancelled();
        }

        /** Called when a file or folder cannot be opened, for example without permission. */
        @Override
        public FileVisitResult visitFileFailed(Path path, IOException failure) throws IOException {
            if (path.equals(root)) {
                throw failure;
            }
            // Nobody can tell whether it is a file or a folder.
            boolean excluded = exclusions.matchesFile(relative(path))
                    || exclusions.matchesFolder(relative(path));
            skip(path, excluded ? SkipReason.EXCLUDED_PATH : SkipReason.UNREADABLE);
            reportProgress(path);
            return continueUnlessCancelled();
        }

        /** Called after a folder's contents. The failure is set if listing them stopped early. */
        @Override
        public FileVisitResult postVisitDirectory(Path directory, IOException failure)
                throws IOException {
            if (failure != null) {
                if (directory.equals(root)) {
                    throw failure;
                }
                skip(directory, SkipReason.UNREADABLE);
            }
            return continueUnlessCancelled();
        }

        private Optional<SkipReason> findSkipReason(Path file, BasicFileAttributes attributes) {
            if (exclusions.matchesFile(relative(file))) {
                return Optional.of(SkipReason.EXCLUDED_PATH);
            }
            if (attributes.isSymbolicLink()) {
                return Optional.of(SkipReason.LINK);
            }
            if (!attributes.isRegularFile()) {
                return Optional.of(SkipReason.NOT_REGULAR_FILE);
            }
            try {
                for (FileRule rule : rules) {
                    Optional<SkipReason> reason = rule.check(file, attributes);
                    if (reason.isPresent()) {
                        return reason;
                    }
                }
                return Optional.empty();
            } catch (IOException e) {
                return Optional.of(SkipReason.UNREADABLE);
            }
        }

        /**
         * Detects Windows junctions, which are folder links that Java reports as ordinary
         * folders. Following one could leave the project or loop forever. Every parent has
         * already been checked, so a folder whose real path differs must itself be a link.
         */
        private boolean isJunction(Path directory, BasicFileAttributes attributes)
                throws IOException {
            return attributes.isOther() && !directory.toRealPath().equals(directory);
        }

        private FileVisitResult skipDirectory(Path directory, SkipReason reason) {
            skip(directory, reason);
            return FileVisitResult.SKIP_SUBTREE;
        }

        private void skip(Path path, SkipReason reason) {
            skipped.add(new SkippedPath(relative(path), reason));
        }

        private void reportProgress(Path file) {
            filesExamined++;
            listener.onFileExamined(filesExamined, relative(file));
        }

        private FileVisitResult continueUnlessCancelled() {
            if (Thread.currentThread().isInterrupted()) {
                cancelled = true;
                return FileVisitResult.TERMINATE;
            }
            return FileVisitResult.CONTINUE;
        }

        private String relative(Path path) {
            return root.relativize(path).toString().replace('\\', '/');
        }
    }
}
