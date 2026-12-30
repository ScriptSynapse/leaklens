package shop;

class StorageClient {

    private static final String PASSWORD_LABEL = "Password";
    private final String accessKeyId = "%AWS_ACCESS_KEY%";
    private final String password = System.getenv("STORAGE_PASSWORD");

    void connect() {
        if (password == null) {
            throw new IllegalStateException("Enter the storage password first");
        }
    }
}
