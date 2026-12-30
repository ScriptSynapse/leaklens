package com.leaklens.git;

/**
 * One file that a commit changed, compared with the commit before it on the main line.
 *
 * @param path exact name of the file. Each character stands for one byte, so two different names
 *             always stay different. Use {@link GitText#decode} to show it
 * @param blob hash of the new contents, or empty if the commit removed the file
 */
public record FileChange(String path, String blob) {
}
