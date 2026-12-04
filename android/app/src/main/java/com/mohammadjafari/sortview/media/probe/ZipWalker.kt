package com.mohammadjafari.sortview.media.probe

import com.mohammadjafari.sortview.media.MediaGroup
import java.io.EOFException
import java.io.File
import java.io.IOException
import java.util.zip.CRC32
import java.util.zip.DataFormatException
import java.util.zip.ZipException
import kotlin.math.min
import org.apache.commons.compress.archivers.zip.UnsupportedZipFeatureException
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry
import org.apache.commons.compress.archivers.zip.ZipFile as CommonsZipFile

/** Configurable safety ceilings for Deep ZIP verification (injectable in JVM tests). */
data class ZipDeepLimits(
    val maxEntries: Int = 5_000,
    val maxUncompressedBytes: Long = 256L * 1024 * 1024,
    val maxRatio: Double = 100.0,
    val maxElapsedMs: Long = 10_000L,
) {
    companion object {
        val DEFAULT = ZipDeepLimits()
    }
}

/**
 * Pure JVM structural & deep ZIP archive verifier (S24a + S24b / v1.6.2 R7).
 *
 * - **Quick**: locates EOCD (`PK\x05\x06`) allowing trailing data/zeros
 *   (`i + 22 + commentLen <= tail.size`), computes `prefix = eocdOffset - (cdOffset + cdSize)`
 *   for SFX/prefixed archives, and checks the Central Directory signature at
 *   `cdOffset + prefix`. Missing EOCD -> [IntegrityStatus.DEFINITELY_CORRUPT];
 *   CD offset/signature mismatch -> [IntegrityStatus.SUSPECT] (never false-positive).
 * - **Deep**: uses Apache Commons Compress [CommonsZipFile] + `canReadEntryData`
 *   to skip encrypted entries (traditional PKWARE / WinZip AES) and non-standard
 *   compression methods (bzip2 / LZMA / Deflate64 / AES). Only unencrypted
 *   STORED/DEFLATED payload corruption / CRC mismatch produces
 *   [IntegrityStatus.DEFINITELY_CORRUPT]. Zip-bomb limits return
 *   [IntegrityStatus.SUSPECT] (`ZIP_BOMB_LIMIT`) cleanly via the outer `zipUse@` label.
 */
object ZipTailReader {

    private const val EOCD_MIN_SIZE = 22
    private const val MAX_TAIL_WINDOW = 131_072 // 128 KB: EOCD + max 64 KB comment + trailing data
    private const val COPY_BUF_SIZE = 16 * 1024

    fun verify(
        src: ProbeSource,
        file: File?,
        kind: MediaGroup,
        depth: ProbeDepth,
        limits: ZipDeepLimits = ZipDeepLimits.DEFAULT,
    ): ProbeResult {
        val len = src.length
        if (len < EOCD_MIN_SIZE.toLong()) {
            return ProbeResult(kind, IntegrityStatus.DEFINITELY_CORRUPT, ProbeReason.ZIP_INVALID_STRUCTURE)
        }

        // 1. Quick: locate End Of Central Directory (PK\x05\x06) inside the tail window.
        val tailLen = min(len, MAX_TAIL_WINDOW.toLong()).toInt()
        val tailStart = len - tailLen
        val tail = src.readBytesAt(tailStart, tailLen)
        val eocdIdx = findEocdIndex(tail, tailStart)
        if (eocdIdx < 0) {
            return ProbeResult(kind, IntegrityStatus.DEFINITELY_CORRUPT, ProbeReason.ZIP_INVALID_STRUCTURE)
        }

        val eocdOffset = tailStart + eocdIdx
        val totalEntries = ((tail[eocdIdx + 10].toInt() and 0xFF)) or
            ((tail[eocdIdx + 11].toInt() and 0xFF) shl 8)
        val cdSize = u32le(tail, eocdIdx + 12)
        val cdOffset = u32le(tail, eocdIdx + 16)

        // Allow ZIP64 sentinel values (0xFFFF / 0xFFFFFFFF) without false positives.
        val isZip64 = cdSize == 0xFFFFFFFFL || cdOffset == 0xFFFFFFFFL || totalEntries == 0xFFFF
        if (!isZip64) {
            val prefix = eocdOffset - (cdOffset + cdSize)
            if (prefix < 0L) {
                return ProbeResult(kind, IntegrityStatus.SUSPECT, ProbeReason.ZIP_INVALID_STRUCTURE)
            }
            if (totalEntries > 0) {
                val actualCdOffset = cdOffset + prefix
                if (actualCdOffset < 0L || actualCdOffset + 4L > len) {
                    return ProbeResult(kind, IntegrityStatus.SUSPECT, ProbeReason.ZIP_INVALID_STRUCTURE)
                }
                val cdSig = src.readBytesAt(actualCdOffset, 4)
                if (cdSig.size < 4 ||
                    cdSig[0].toInt() != 0x50 || cdSig[1].toInt() != 0x4B ||
                    cdSig[2].toInt() != 0x01 || cdSig[3].toInt() != 0x02
                ) {
                    return ProbeResult(kind, IntegrityStatus.SUSPECT, ProbeReason.ZIP_INVALID_STRUCTURE)
                }
            }
        }

        if (depth == ProbeDepth.QUICK || file == null) {
            return ProbeResult(kind, IntegrityStatus.OK, ProbeReason.OK)
        }

        // 2. Deep: verify unencrypted STORED/DEFLATED entries via Commons Compress.
        return verifyDeepZip(file, kind, limits)
    }

    @Suppress("DEPRECATION")
    internal fun verifyDeepZip(
        file: File,
        kind: MediaGroup,
        limits: ZipDeepLimits = ZipDeepLimits.DEFAULT,
    ): ProbeResult {
        val startMs = System.currentTimeMillis()
        var entriesSeen = 0
        var verifiedEntries = 0
        var skippedProtectedOrUnsupported = false
        var totalUncompressed = 0L
        val buf = ByteArray(COPY_BUF_SIZE)

        val zf = try {
            CommonsZipFile(file)
        } catch (_: Throwable) {
            // Quick already verified EOCD; constructor failure on unusual ZIP/SFX stays SUSPECT.
            return ProbeResult(kind, IntegrityStatus.SUSPECT, ProbeReason.ZIP_CRC_MISMATCH)
        }

        return zf.use(zipUse@{ zip ->
            val entries = zip.entries
            while (entries.hasMoreElements()) {
                entriesSeen++
                if (entriesSeen > limits.maxEntries) {
                    return@zipUse ProbeResult(kind, IntegrityStatus.SUSPECT, ProbeReason.ZIP_BOMB_LIMIT)
                }
                if (System.currentTimeMillis() - startMs > limits.maxElapsedMs) {
                    return@zipUse ProbeResult(kind, IntegrityStatus.SUSPECT, ProbeReason.ZIP_BOMB_LIMIT)
                }

                val entry = entries.nextElement()
                if (entry.isDirectory) continue

                val gpb = entry.generalPurposeBit
                val encrypted = gpb != null && (gpb.usesEncryption() || gpb.usesStrongEncryption())
                val method = entry.method
                val standardMethod = method == ZipArchiveEntry.STORED || method == ZipArchiveEntry.DEFLATED
                if (encrypted || !standardMethod || !zip.canReadEntryData(entry)) {
                    // Encrypted (PKWARE / AES) or non-standard method (bzip2 / LZMA / Deflate64): never corrupt!
                    skippedProtectedOrUnsupported = true
                    continue
                }

                val compSize = entry.compressedSize
                val crc = CRC32()
                var entryBytes = 0L
                try {
                    val stream = zip.getInputStream(entry)
                    if (stream == null) {
                        skippedProtectedOrUnsupported = true
                        continue
                    }
                    stream.use { input ->
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            crc.update(buf, 0, n)
                            entryBytes += n
                            totalUncompressed += n
                            if (totalUncompressed > limits.maxUncompressedBytes) {
                                return@zipUse ProbeResult(kind, IntegrityStatus.SUSPECT, ProbeReason.ZIP_BOMB_LIMIT)
                            }
                            if (compSize > 0L && entryBytes > 64L * 1024 &&
                                entryBytes.toDouble() / compSize.toDouble() > limits.maxRatio
                            ) {
                                return@zipUse ProbeResult(kind, IntegrityStatus.SUSPECT, ProbeReason.ZIP_BOMB_LIMIT)
                            }
                            if (System.currentTimeMillis() - startMs > limits.maxElapsedMs) {
                                return@zipUse ProbeResult(kind, IntegrityStatus.SUSPECT, ProbeReason.ZIP_BOMB_LIMIT)
                            }
                        }
                    }
                } catch (_: UnsupportedZipFeatureException) {
                    // UnsupportedZipFeatureException extends ZipException; never mark unsupported features corrupt (R7).
                    skippedProtectedOrUnsupported = true
                    continue
                } catch (_: ZipException) {
                    return@zipUse ProbeResult(kind, IntegrityStatus.DEFINITELY_CORRUPT, ProbeReason.ZIP_CRC_MISMATCH)
                } catch (_: DataFormatException) {
                    return@zipUse ProbeResult(kind, IntegrityStatus.DEFINITELY_CORRUPT, ProbeReason.ZIP_CRC_MISMATCH)
                } catch (_: EOFException) {
                    return@zipUse ProbeResult(kind, IntegrityStatus.DEFINITELY_CORRUPT, ProbeReason.ZIP_CRC_MISMATCH)
                } catch (_: IOException) {
                    // Distinguish transient storage disconnect/unmount from stream corruption (R7).
                    if (!file.exists() || !file.canRead()) {
                        return@zipUse ProbeResult(kind, IntegrityStatus.SUSPECT, ProbeReason.UNREADABLE_FILE)
                    }
                    return@zipUse ProbeResult(kind, IntegrityStatus.DEFINITELY_CORRUPT, ProbeReason.ZIP_CRC_MISMATCH)
                } catch (_: Throwable) {
                    return@zipUse ProbeResult(kind, IntegrityStatus.SUSPECT, ProbeReason.ZIP_CRC_MISMATCH)
                }

                val expectedCrc = entry.crc
                if (expectedCrc >= 0L && crc.value != expectedCrc) {
                    return@zipUse ProbeResult(kind, IntegrityStatus.DEFINITELY_CORRUPT, ProbeReason.ZIP_CRC_MISMATCH)
                }
                val expectedSize = entry.size
                if (expectedSize >= 0L && entryBytes != expectedSize) {
                    return@zipUse ProbeResult(kind, IntegrityStatus.DEFINITELY_CORRUPT, ProbeReason.ZIP_CRC_MISMATCH)
                }
                verifiedEntries++
            }

            if (verifiedEntries == 0 && skippedProtectedOrUnsupported) {
                ProbeResult(kind, IntegrityStatus.UNSUPPORTED, ProbeReason.UNSUPPORTED_FORMAT)
            } else {
                ProbeResult(kind, IntegrityStatus.OK, ProbeReason.OK)
            }
        })
    }

    /**
     * Scans backwards for a valid EOCD (`PK\x05\x06`) with `i + 22 + commentLen <= tail.size`
     * (permitting trailing zeros or appended data after the ZIP archive).
     * Prefers candidates whose CD range fits before the EOCD so accidental `PK\x05\x06`
     * bytes inside trailing data do not shadow the real EOCD.
     */
    private fun findEocdIndex(tail: ByteArray, tailStart: Long): Int {
        var fallback = -1
        var i = tail.size - EOCD_MIN_SIZE
        while (i >= 0) {
            if (tail[i].toInt() == 0x50 &&
                tail[i + 1].toInt() == 0x4B &&
                tail[i + 2].toInt() == 0x05 &&
                tail[i + 3].toInt() == 0x06
            ) {
                val commentLen = (tail[i + 20].toInt() and 0xFF) or
                    ((tail[i + 21].toInt() and 0xFF) shl 8)
                if (i + EOCD_MIN_SIZE + commentLen <= tail.size) {
                    val totalEntries = (tail[i + 10].toInt() and 0xFF) or
                        ((tail[i + 11].toInt() and 0xFF) shl 8)
                    val cdSize = u32le(tail, i + 12)
                    val cdOffset = u32le(tail, i + 16)
                    val isZip64 = cdSize == 0xFFFFFFFFL || cdOffset == 0xFFFFFFFFL || totalEntries == 0xFFFF
                    if (isZip64 || cdOffset + cdSize <= tailStart + i) {
                        return i
                    }
                    if (fallback < 0) fallback = i
                }
            }
            i--
        }
        return fallback
    }
}
