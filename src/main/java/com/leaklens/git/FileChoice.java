package com.leaklens.git;

/** Decides by their readable names which parts of a repository matter. */
public interface FileChoice {

    /** Whether to look into a folder. Nothing below a folder that is left out is read. */
    boolean includesFolder(String name);

    boolean includesFile(String name);
}
