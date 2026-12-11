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

import ch.cyberduck.core.transfer.TransferProgress;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class TransferControllerTest {

    @Test
    public void testFractionOfKnownTotal() {
        assertEquals(0.25d, TransferController.fractionOf(new TransferProgress(400L, 100L), false), 0d);
        assertEquals(1d, TransferController.fractionOf(new TransferProgress(400L, 400L), false), 0d);
        // More than the total, as after a resume
        assertEquals(1d, TransferController.fractionOf(new TransferProgress(400L, 500L), false), 0d);
    }

    @Test
    public void testFractionNotKnownWhileFoldersAreListed() {
        // The total is still growing
        assertTrue(TransferController.fractionOf(new TransferProgress(400L, 100L, "100 B of 400 B", -1d, false), false) < 0d);
        assertEquals(0.25d, TransferController.fractionOf(new TransferProgress(400L, 100L, "100 B of 400 B", -1d, true), false), 0d);
    }

    @Test
    public void testFractionWithoutSize() {
        assertTrue(TransferController.fractionOf(null, false) < 0d);
        assertEquals(1d, TransferController.fractionOf(null, true), 0d);
        assertTrue(TransferController.fractionOf(new TransferProgress(0L, 0L), false) < 0d);
        assertEquals(1d, TransferController.fractionOf(new TransferProgress(0L, 0L), true), 0d);
    }
}
