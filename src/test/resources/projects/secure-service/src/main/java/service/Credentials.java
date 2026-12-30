package service;

final class Credentials {

    static final String PASSWORD_FIELD = "password";
    static final String TOKEN_HEADER = "X-Auth-Token";
    static final String PEM_START = "-----BEGIN PRIVATE KEY-----";
    static final String ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789";

    static String databasePassword() {
        String password = System.getenv("DB_PASSWORD");
        return password == null ? "" : password;
    }
}
