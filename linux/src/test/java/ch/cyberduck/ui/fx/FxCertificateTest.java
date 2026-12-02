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

import ch.cyberduck.core.CertificateTrustCallback;
import ch.cyberduck.core.DefaultCertificateStore;
import ch.cyberduck.core.UserDateFormatterFactory;
import ch.cyberduck.core.date.UserDateFormatter;
import ch.cyberduck.core.exception.ConnectionCanceledException;

import org.junit.Test;

import javax.net.ssl.X509TrustManager;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.fail;
import static org.junit.Assert.assertTrue;

public class FxCertificateTest {

    @Test
    public void testTrustAccepted() throws Exception {
        final FakeDialogService dialogs = new FakeDialogService();
        new FxCertificateTrustCallback(dialogs).prompt("example.net", null, Collections.singletonList(TestCertificates.selfSigned("example.net", 30)));
        assertTrue(dialogs.titles.get(0).contains("example.net"));
    }

    @Test(expected = ConnectionCanceledException.class)
    public void testTrustDenied() throws Exception {
        final FakeDialogService dialogs = new FakeDialogService();
        dialogs.confirmation = DialogService.Confirmation.NO;
        new FxCertificateTrustCallback(dialogs).prompt("example.net", null, Collections.singletonList(TestCertificates.selfSigned("example.net", 30)));
    }

    @Test(expected = ConnectionCanceledException.class)
    public void testNoCertificate() throws Exception {
        new FxCertificateTrustCallback(new FakeDialogService()).prompt("example.net", null, Collections.emptyList());
    }

    @Test
    public void testDescription() throws Exception {
        final String text = FxCertificateTrustCallback.describe("example.net", null, TestCertificates.selfSigned("example.net", 30));
        assertTrue(text.contains("CN=example.net"));
        assertTrue(text.contains("SHA-256 fingerprint:"));
        assertFalse(text.contains("expired"));
        // 32 bytes as hex pairs separated by colons, on two lines that fit the dialog
        final String[] fingerprint = text.substring(text.indexOf("SHA-256 fingerprint:") + "SHA-256 fingerprint:".length()).trim().split("\\R");
        assertEquals(2, fingerprint.length);
        for(String line : fingerprint) {
            assertTrue(line, line.matches("([0-9A-F]{2}:){15}[0-9A-F]{2}"));
        }
    }

    @Test
    public void testDescriptionDatesInFormatOfUser() throws Exception {
        final X509Certificate certificate = TestCertificates.selfSigned("example.net", 30);
        final String text = FxCertificateTrustCallback.describe("example.net", null, certificate);
        final UserDateFormatter dates = UserDateFormatterFactory.get();
        assertTrue(text, text.contains("Valid from: " + dates.getMediumFormat(certificate.getNotBefore().getTime(), false)));
        assertTrue(text, text.contains("Valid until: " + dates.getMediumFormat(certificate.getNotAfter().getTime(), false)));
        // Not the form of Date.toString
        assertFalse(text, text.contains(certificate.getNotAfter().toString()));
    }

    @Test
    public void testFingerprintLines() {
        assertEquals(String.format("AA:BB%nCC:DD"), FxCertificateTrustCallback.lines("AA:BB:CC:DD"));
        assertEquals("AA", FxCertificateTrustCallback.lines("AA"));
        assertEquals("", FxCertificateTrustCallback.lines(""));
    }

    @Test
    public void testDescriptionExpired() throws Exception {
        assertTrue(FxCertificateTrustCallback.describe("example.net", null, TestCertificates.selfSigned("example.net", -2)).contains("expired"));
    }

    @Test
    public void testDescriptionWithMessageOfStore() throws Exception {
        final String text = FxCertificateTrustCallback.describe("example.net", "The certificate for this server has expired. Connect anyway?",
            TestCertificates.selfSigned("example.net", -2));
        assertTrue(text.startsWith("The certificate for this server has expired. Connect anyway?\n\n"));
        // Said once, by the store
        assertEquals(text.indexOf("expired"), text.lastIndexOf("expired"));
        assertFalse(text.contains("is not trusted by this computer"));
        assertTrue(text.contains("CN=example.net"));
        assertTrue(text.contains("SHA-256 fingerprint:"));
    }

    @Test
    public void testStoreGivesItsReasonsToThePrompt() throws Exception {
        // Self-signed, expired and for another host
        final List<X509Certificate> chain = Collections.singletonList(TestCertificates.selfSigned("other.net", -2));
        final FakeDialogService dialogs = new FakeDialogService();
        assertTrue(new DefaultCertificateStore().verify(new FxCertificateTrustCallback(dialogs), "example.net", chain));
        // One question with every reason
        assertEquals(1, dialogs.titles.size());
        final String text = dialogs.messages.get(0);
        assertTrue(text, text.contains("has expired"));
        assertTrue(text, text.contains("is invalid"));
        assertTrue(text, text.contains("unknown certifying authority"));
        assertTrue(text, text.contains("pretending to be example.net"));
        assertTrue(text, text.contains("CN=other.net"));
    }

    @Test
    public void testStoreTrustsWhenUserContinues() throws Exception {
        final List<X509Certificate> chain = Collections.singletonList(TestCertificates.selfSigned("example.net", 30));
        assertTrue(new DefaultCertificateStore().verify((hostname, message, certificates) -> {
        }, "example.net", chain));
    }

    @Test
    public void testStoreDoesNotTrustWhenUserCancels() throws Exception {
        final List<X509Certificate> chain = Collections.singletonList(TestCertificates.selfSigned("example.net", 30));
        final CertificateTrustCallback cancel = (hostname, message, certificates) -> {
            throw new ConnectionCanceledException();
        };
        assertFalse(new DefaultCertificateStore().verify(cancel, "example.net", chain));
    }

    @Test
    public void testStoreDoesNotTrustEmptyChain() {
        assertFalse(new DefaultCertificateStore().verify((hostname, message, certificates) -> {
        }, "example.net", Collections.emptyList()));
    }

    @Test
    public void testStoreTrustsChainOfRuntimeWithoutAsking() throws Exception {
        final List<X509Certificate> chain = Collections.singletonList(TestCertificates.selfSigned("example.net", 30));
        final CertificateTrustCallback noPrompt = (hostname, message, certificates) -> fail("Trusted certificate must not be asked about");
        assertTrue(new DefaultCertificateStore(new AcceptingTrustManager()).verify(noPrompt, "example.net", chain));
    }

    @Test
    public void testStoreAsksWhenNameDoesNotMatch() throws Exception {
        final List<X509Certificate> chain = Collections.singletonList(TestCertificates.selfSigned("other.net", 30));
        final FakeDialogService dialogs = new FakeDialogService();
        assertTrue(new DefaultCertificateStore(new AcceptingTrustManager()).verify(new FxCertificateTrustCallback(dialogs), "example.net", chain));
        assertEquals(1, dialogs.titles.size());
    }

    @Test
    public void testStoreAsksWhenRuntimeDoesNotTrust() throws Exception {
        // A self-signed certificate is not trusted by the runtime
        final List<X509Certificate> chain = Collections.singletonList(TestCertificates.selfSigned("example.net", 30));
        final FakeDialogService dialogs = new FakeDialogService();
        assertTrue(new DefaultCertificateStore().verify(new FxCertificateTrustCallback(dialogs), "example.net", chain));
        assertEquals(1, dialogs.titles.size());
    }

    /**
     * Stands in for the runtime with a chain it trusts
     */
    private static final class AcceptingTrustManager implements X509TrustManager {
        @Override
        public void checkClientTrusted(final X509Certificate[] chain, final String authType) {
        }

        @Override
        public void checkServerTrusted(final X509Certificate[] chain, final String authType) throws CertificateException {
            if(chain.length == 0) {
                throw new CertificateException("No chain");
            }
        }

        @Override
        public X509Certificate[] getAcceptedIssuers() {
            return new X509Certificate[0];
        }
    }
}
