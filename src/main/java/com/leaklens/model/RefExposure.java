package com.leaklens.model;

/**
 * A branch, tag or other name that leads to a credential.
 *
 * @param ref   the name
 * @param atTip whether the newest commit still contains the credential. If not, only an older
 *              commit behind it does
 */
public record RefExposure(GitRef ref, boolean atTip) {
}
