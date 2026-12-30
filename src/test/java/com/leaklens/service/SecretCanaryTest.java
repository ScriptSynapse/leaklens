package com.leaklens.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.leaklens.SyntheticRepository;
import com.leaklens.SyntheticSecrets;
import com.leaklens.exception.LeakLensException;
import com.leaklens.exception.ReportException;
import com.leaklens.model.CaseEventKind;
import com.leaklens.model.ExposureCase;
import com.leaklens.model.ScanSummary;
import com.leaklens.reports.ReportFormat;
import com.leaklens.scanner.ScanOptions;
import com.leaklens.util.ErrorDetails;

/**
 * Sends invented credentials through everything LEAKLENS does and then looks for them in all it
 * left behind: files, reports, console output, temporary files, messages and printed objects.
 */
class SecretCanaryTest {

    private static final List<String> CANARIES = List.of(SyntheticSecrets.PASSWORD,
            SyntheticSecrets.AWS_ACCESS_KEY, SyntheticSecrets.GITHUB_TOKEN,
            SyntheticSecrets.STRIPE_KEY, SyntheticSecrets.jwt());

    @TempDir
    private Path folder;
    private final StringBuilder traces = new StringBuilder();

    @Test
    void leavesNoTraceOfACredential() throws Exception {
        Path project = createProject();
        Set<Path> before = temporaryFiles();
        ByteArrayOutputStream console = new ByteArrayOutputStream();
        PrintStream out = System.out;
        PrintStream err = System.err;
        try (PrintStream captured = new PrintStream(console, true, StandardCharsets.UTF_8)) {
            System.setOut(captured);
            System.setErr(captured);
            useEverything(project);
        } finally {
            System.setOut(out);
            System.setErr(err);
        }

        traces.append(console.toString(StandardCharsets.UTF_8));
        readFiles(folder.resolve("data"));
        readFiles(folder.resolve("reports"));
        for (Path file : temporaryFiles()) {
            if (!before.contains(file)) {
                readFiles(file);
            }
        }

        String everything = traces.toString();
        assertTrue(everything.contains("app.properties"), "the search itself works");
        for (String secret : CANARIES) {
            for (String form : formsOf(secret)) {
                assertFalse(everything.contains(form), "a credential left a trace");
            }
        }
    }

    private void useEverything(Path project) throws Exception {
        ApplicationServices services = ApplicationServices.open(folder.resolve("data"));
        var result = services.scans().scan(project, new SilentListener());
        assertEquals(CANARIES.size(), result.findings().size(), "every credential is found");
        print(result);
        ScanSummary scan = services.history().save(result);
        print(scan);
        print(services.history().findFindings(List.of(scan)));
        print(services.history().findAuditLog(50));

        var saved = services.timelines(ScanOptions.defaults()).investigate(project.toString(),
                new SilentListener(), (finished, total) -> { });
        print(saved);
        List<ExposureCase> cases = services.cases().findCases(
                services.cases().findInvestigatedProjects().getFirst().id());
        assertEquals(CANARIES.size(), cases.size());
        print(cases);
        for (String secret : CANARIES) {
            fail(() -> services.cases().takeStep(cases.getFirst().id(), CaseEventKind.NOTE,
                    "The value was " + secret));
        }

        for (ReportFormat format : ReportFormat.values()) {
            Path scanReport = folder.resolve("reports/scan." + format.extension());
            Path caseReport = folder.resolve("reports/case." + format.extension());
            services.reports().export(scan, format, true, scanReport);
            services.reports().exportCase(cases.getFirst().id(), format, true, true, caseReport);
            // A folder that is not empty cannot be replaced by a report.
            Path blocked = Files.createDirectories(folder.resolve("blocked." + format.extension()));
            Files.writeString(Files.createDirectory(blocked.resolve("inside")).resolve("x"), "x");
            assertThrows(ReportException.class,
                    () -> services.reports().export(scan, format, true, blocked));
            fail(() -> services.reports().export(scan, format, true, blocked));
        }
    }

    private Path createProject() throws Exception {
        Path project = folder.resolve("shop");
        StringBuilder text = new StringBuilder("db.password=" + CANARIES.getFirst() + "\n");
        for (int i = 1; i < CANARIES.size(); i++) {
            text.append("service").append(i).append(".token=").append(CANARIES.get(i)).append('\n');
        }
        SyntheticRepository repository = new SyntheticRepository(project);
        repository.commit("main", "old/app.properties", text.toString());
        repository.commit("main", "old/app.properties", SyntheticRepository.DELETED,
                "app.properties", text.toString());
        repository.create();
        return project;
    }

    @FunctionalInterface
    private interface Action {
        void run() throws LeakLensException;
    }

    /** Records everything that a user could be shown about a failure. */
    private void fail(Action action) {
        LeakLensException error = assertThrows(LeakLensException.class, action::run);
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            print(cause);
        }
        print(error.suggestion());
        print(ErrorDetails.describe(error));
    }

    private void print(Object value) {
        traces.append(value).append('\n');
    }

    private void readFiles(Path start) throws IOException {
        if (Files.notExists(start)) {
            return; // Another test has cleaned up in the meantime.
        }
        try (Stream<Path> files = Files.walk(start)) {
            for (Path file : files.filter(Files::isRegularFile).toList()) {
                byte[] content = Files.readAllBytes(file);
                traces.append(new String(content, StandardCharsets.ISO_8859_1));
                if (file.toString().endsWith(".pdf")) {
                    try (var document = Loader.loadPDF(content)) {
                        traces.append(new PDFTextStripper().getText(document).replaceAll("\\s", ""));
                    }
                }
            }
        }
    }

    private static Set<Path> temporaryFiles() throws IOException {
        try (Stream<Path> files = Files.list(Path.of(System.getProperty("java.io.tmpdir")))) {
            return new LinkedHashSet<>(files.filter(file ->
                    file.getFileName().toString().startsWith("leaklens")).toList());
        }
    }

    /** Also looks for forms from which the credential could be guessed or decoded. */
    private static List<String> formsOf(String secret) throws Exception {
        byte[] bytes = secret.getBytes(StandardCharsets.UTF_8);
        List<String> forms = new ArrayList<>(List.of(secret,
                new String(secret.getBytes(StandardCharsets.UTF_16LE), StandardCharsets.ISO_8859_1),
                Base64.getEncoder().withoutPadding().encodeToString(bytes),
                HexFormat.of().formatHex(bytes),
                new StringBuilder(secret).reverse().toString(),
                secret.substring(secret.length() / 2)));
        for (String algorithm : List.of("MD5", "SHA-1", "SHA-256", "SHA-512")) {
            forms.add(HexFormat.of().formatHex(MessageDigest.getInstance(algorithm).digest(bytes)));
        }
        return forms;
    }
}
