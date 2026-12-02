package ch.cyberduck.ui.fx;

/*
 * Copyright (c) 2002-2026 iterate GmbH. All rights reserved.
 * https://cyberduck.io/
 *
 * This program is free software; you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 */

import ch.cyberduck.core.Credentials;
import ch.cyberduck.core.Host;
import ch.cyberduck.core.LoginOptions;
import ch.cyberduck.core.transfer.TransferAction;

import java.util.List;

/**
 * Questions asked to the user. Separated from the callbacks of the core so that they can be tested without a window.
 * Implementations may be called from any thread and block until the user has answered.
 */
public interface DialogService {

    /**
     * @param bookmark Connection the credentials are for
     * @param username Suggested username or null
     * @param title    Short summary
     * @param reason   Explanation, for example why the previous login failed
     * @param options  Which fields to show
     * @return Input of the user or null if cancelled
     */
    Credentials credentials(Host bookmark, String username, String title, String reason, LoginOptions options);

    /**
     * @param title         Short summary
     * @param message       Details
     * @param defaultButton Label to continue
     * @param cancelButton  Label to cancel
     * @param suppressible  Offer to never ask again
     */
    Confirmation confirm(String title, String message, String defaultButton, String cancelButton, boolean suppressible);

    /**
     * Ask about something that is risky to accept, such as a certificate that is not trusted. The button to cancel is
     * the default, so that the Enter key does not accept.
     *
     * @param title        Short summary
     * @param message      Details
     * @param acceptButton Label to continue
     * @param cancelButton Label to cancel
     * @return True if the user chose to continue
     */
    boolean caution(String title, String message, String acceptButton, String cancelButton);

    /**
     * Ask for a line of text, for example the name of a new folder
     *
     * @param title   Short summary
     * @param message What is asked for
     * @param initial Suggested text
     * @return Text typed by the user or null if cancelled
     */
    String input(String title, String message, String initial);

    /**
     * Ask what to do when a file of a transfer already exists
     *
     * @param title   Short summary
     * @param message Which file exists
     * @param actions Choices to offer
     * @return Chosen action or null if the transfer should be cancelled
     */
    TransferAction action(String title, String message, List<TransferAction> actions);

    /**
     * Report a failure and wait until it has been acknowledged
     */
    void error(String title, String message);

    /**
     * Show a notice while waiting for something outside of the application, such as the login in a web browser. Does
     * not block.
     *
     * @param cancel Called if the user gives up waiting
     * @return Closes the notice when what was waited for has arrived
     */
    Runnable waiting(String title, String message, Runnable cancel);

    /**
     * @param accepted   True if the user chose to continue
     * @param suppressed True if the user asked never to be asked again
     */
    record Confirmation(boolean accepted, boolean suppressed) {
        public static final Confirmation YES = new Confirmation(true, false);
        public static final Confirmation NO = new Confirmation(false, false);
    }
}
