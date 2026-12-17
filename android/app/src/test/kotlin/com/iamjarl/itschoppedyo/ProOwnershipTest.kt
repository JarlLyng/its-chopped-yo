package com.iamjarl.itschoppedyo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What Google Play's purchases mean for Pro (Store.kt). */
class ProOwnershipTest {
    private val pro = Store.PRO_ID

    private fun seen(
        products: List<String> = listOf(pro),
        purchased: Boolean = true,
        pending: Boolean = false,
        acknowledged: Boolean = true,
        token: String = "t",
    ) = ProOwnership.Seen(products, purchased, pending, acknowledged, token)

    @Test fun noPurchasesOwnNothing() {
        val a = ProOwnership.read(emptyList(), pro)
        assertFalse(a.owns)
        assertFalse(a.pending)
        assertTrue(a.toAcknowledge.isEmpty())
    }

    @Test fun aPurchasedProOpensPro() {
        assertTrue(ProOwnership.read(listOf(seen()), pro).owns)
    }

    @Test fun aNewPurchaseIsAcknowledgedOnce() {
        val a = ProOwnership.read(listOf(seen(acknowledged = false, token = "new")), pro)
        assertTrue(a.owns)
        assertEquals(listOf("new"), a.toAcknowledge)
    }

    @Test fun aPendingPurchaseOpensNothingAndIsNotAcknowledged() {
        val a = ProOwnership.read(listOf(seen(purchased = false, pending = true, acknowledged = false)), pro)
        assertFalse(a.owns)
        assertTrue(a.pending)
        assertTrue(a.toAcknowledge.isEmpty())
    }

    @Test fun anotherProductOpensNothing() {
        val a = ProOwnership.read(listOf(seen(products = listOf("something.else"), acknowledged = false)), pro)
        assertFalse(a.owns)
        assertTrue(a.toAcknowledge.isEmpty())
    }

    @Test fun anUnspecifiedStateOpensNothing() {
        assertFalse(ProOwnership.read(listOf(seen(purchased = false)), pro).owns)
    }
}
