package dev.burufi.rewrite.aggr.products

import dev.burufi.rewrite.aggr.model.ProductInfo
import dev.burufi.rewrite.aggr.model.ResponseCode
import dev.burufi.rewrite.aggr.model.ResponseSection
import dev.burufi.rewrite.aggr.model.ResponseTechData
import dev.burufi.rewrite.aggr.products.client.LocalFallbackResponseSection
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import reactor.core.publisher.Mono
import reactor.test.StepVerifier
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class DownstreamCallExecutorTest {


    @Test
    fun `does not call downstream until subscription and invokes it for each subscription`() {
        var calls = 0
        val section = successSection()
        val mono = DownstreamCallExecutor.execute<ProductInfo> {
            calls++
            section
        }

        assertEquals(0, calls)
        assertSame(section, mono.block())
        assertEquals(1, calls)
        assertSame(section, mono.block())
        assertEquals(2, calls)
    }

    @Test
    fun `executes the blocking call on a bounded elastic thread`() {
        val subscribingThread = Thread.currentThread()
        lateinit var callingThread: Thread

        DownstreamCallExecutor.execute<ProductInfo> {
            callingThread = Thread.currentThread()
            successSection()
        }.block()

        assertNotSame(subscribingThread, callingThread)
        assertTrue(callingThread.name.startsWith("boundedElastic-"))
    }

    @Test
    fun `starts independent downstream calls before either completes`() {
        val callsStarted = CountDownLatch(2)
        val first = DownstreamCallExecutor.execute { coordinatedCall(callsStarted) }
        val second = DownstreamCallExecutor.execute { coordinatedCall(callsStarted) }

        val result = Mono.zip(first, second).block()!!

        assertEquals("product-100", result.t1.data.id)
        assertEquals("product-100", result.t2.data.id)
    }

    @Test
    fun `measures failed call and fallback duration`() {
        val section = fallbackSection()

        val result = DownstreamCallExecutor.execute {
            Thread.sleep(25)
            section
        }.block()!!

        assertSame(section, result)
        assertNull(result.data)
        assertTrue(result.techData.elapsedMs >= 10)
        assertEquals(ResponseCode.TIMEOUT, result.techData.responseCode)
    }

    @Test
    fun `preserves provider elapsed time for successful responses`() {
        val section = successSection()

        val result = DownstreamCallExecutor.execute<ProductInfo> { section }.block()!!

        assertSame(section, result)
        assertEquals(7, result.techData.elapsedMs)
    }

    @Test
    fun `preserves provider elapsed time for HTTP error responses`() {
        val section = ResponseSection<ProductInfo>(
            null,
            ResponseTechData(
                REQUEST_ID,
                "catalog",
                "catalog-test",
                11,
                ResponseCode.HTTP_ERROR,
                "Catalog service returned HTTP 500"
            )
        )

        val result = DownstreamCallExecutor.execute<ProductInfo> {
            Thread.sleep(5)
            section
        }.block()!!

        assertSame(section, result)
        assertEquals(11, result.techData.elapsedMs)
        assertEquals(ResponseCode.HTTP_ERROR, result.techData.responseCode)
    }

    @Test
    fun `propagates unexpected call failures instead of creating a section`() {
        val mono = DownstreamCallExecutor.execute<ProductInfo> {
            throw IllegalStateException("unexpected failure")
        }

        StepVerifier.create(mono)
            .expectErrorMatches {
                it is IllegalStateException && it.message == "unexpected failure"
            }
            .verify()
    }

    private fun coordinatedCall(callsStarted: CountDownLatch): ResponseSection<ProductInfo> {
        callsStarted.countDown()
        check(callsStarted.await(1, TimeUnit.SECONDS)) {
            "Both downstream calls did not start concurrently"
        }
        return successSection()
    }

    private fun successSection() = ResponseSection(
        ProductInfo(
            "product-100",
            "Wireless keyboard",
            "Compact wireless keyboard",
            "Accessories"
        ),
        ResponseTechData(REQUEST_ID, "catalog", "catalog-test", 7)
    )

    private fun fallbackSection() = LocalFallbackResponseSection<ProductInfo>(
        ResponseTechData(
            REQUEST_ID,
            "catalog",
            "aggregator-test",
            0,
            ResponseCode.TIMEOUT,
            "Catalog request timed out"
        )
    )

    private companion object {
        const val REQUEST_ID = "request-123"
    }
}
