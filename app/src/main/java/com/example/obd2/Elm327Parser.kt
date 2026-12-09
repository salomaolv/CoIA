package com.example.obd2

/**
 * Parser determinístico e validador de segurança para comandos e respostas ELM327 / OBD-II.
 * Opera exclusivamente em modo SOMENTE LEITURA (AT de inicialização + Modos 01 e 03).
 */
object Elm327Parser {

    private val ALLOWED_AT_COMMANDS = setOf(
        "ATZ", "ATE0", "ATL0", "ATS0", "ATH0", "ATSP0", "ATDP", "ATDPN", "ATRV"
    )

    private val HEX_CLEAN_REGEX = Regex("[^0-9A-Fa-f]")

    /**
     * Garante que nenhum comando de escrita, apagamento de falhas (Modo 04),
     * atuação bidirecional ou codificação seja enviado ao veículo no MVP.
     */
    fun isSafeReadOnlyCommand(command: String): Boolean {
        val normalized = command.trim().uppercase().replace(" ", "")
        if (normalized.isEmpty()) return false
        if (normalized in ALLOWED_AT_COMMANDS) return true
        // Permitido apenas Modo 01 (dados atuais), Modo 03 (leitura de DTCs), Modo 09 (info básica VIN/calibração se usado)
        return normalized.matches(Regex("^01[0-9A-F]{2}$")) ||
            normalized == "03" ||
            normalized == "0902"
    }

    fun isErrorOrEmptyResponse(raw: String): Boolean {
        val upper = raw.uppercase()
        return upper.isBlank() ||
            "NO DATA" in upper ||
            "UNABLE TO CONNECT" in upper ||
            "BUS INIT" in upper && "ERROR" in upper ||
            "CAN ERROR" in upper ||
            "STOPPED" in upper ||
            upper.trim() == "?"
    }

    /**
     * Extrai bytes hexadecimais limpos de uma linha de resposta OBD2 (ex.: "41 0C 1A F8" -> [0x41, 0x0C, 0x1A, 0xF8]).
     */
    fun extractBytes(raw: String): List<Int> {
        if (isErrorOrEmptyResponse(raw)) return emptyList()
        val lines = raw.replace("\r", "\n")
            .split("\n")
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("SEARCHING") && it != ">" }

        // Prefere a primeira linha que começa com resposta válida 41 ou 43
        val targetLine = lines.firstOrNull { line ->
            val compact = HEX_CLEAN_REGEX.replace(line, "")
            compact.startsWith("41") || compact.startsWith("43")
        } ?: lines.firstOrNull().orEmpty()

        val hexOnly = HEX_CLEAN_REGEX.replace(targetLine, "")
        if (hexOnly.length < 2) return emptyList()

        val evenLength = hexOnly.length - (hexOnly.length % 2)
        return (0 until evenLength step 2).mapNotNull { i ->
            hexOnly.substring(i, i + 2).toIntOrNull(16)
        }
    }

    /**
     * Decodifica resposta do PID 0100 (bitmask dos PIDs 01..20 suportados).
     */
    fun parseSupportedPids01To20(raw: String): Set<ObdPid> {
        val bytes = extractBytes(raw)
        if (bytes.size < 6 || bytes[0] != 0x41 || bytes[1] != 0x00) return emptySet()

        val mask = ((bytes[2].toLong() and 0xFF) shl 24) or
            ((bytes[3].toLong() and 0xFF) shl 16) or
            ((bytes[4].toLong() and 0xFF) shl 8) or
            (bytes[5].toLong() and 0xFF)

        fun isPidSupported(pidNumber: Int): Boolean {
            val bitIndex = 32 - pidNumber
            return bitIndex in 0..31 && ((mask ushr bitIndex) and 1L) == 1L
        }

        val supported = mutableSetOf<ObdPid>()
        if (isPidSupported(0x04)) supported.add(ObdPid.ENGINE_LOAD)
        if (isPidSupported(0x05)) supported.add(ObdPid.COOLANT_TEMP)
        if (isPidSupported(0x06)) supported.add(ObdPid.SHORT_TERM_FUEL_TRIM)
        if (isPidSupported(0x0B)) supported.add(ObdPid.INTAKE_PRESSURE)
        if (isPidSupported(0x0C)) supported.add(ObdPid.RPM)
        if (isPidSupported(0x0D)) supported.add(ObdPid.SPEED)
        if (isPidSupported(0x11)) supported.add(ObdPid.THROTTLE_POS)
        // Tensão via ATRV costuma estar disponível mesmo sem PID 0142
        supported.add(ObdPid.CONTROL_MODULE_VOLTAGE)
        return supported
    }

    fun parseRpm(raw: String): Int? {
        val bytes = extractBytes(raw)
        if (bytes.size < 4 || bytes[0] != 0x41 || bytes[1] != 0x0C) return null
        return ((bytes[2] * 256) + bytes[3]) / 4
    }

    fun parseSpeedKmh(raw: String): Int? {
        val bytes = extractBytes(raw)
        if (bytes.size < 3 || bytes[0] != 0x41 || bytes[1] != 0x0D) return null
        return bytes[2].coerceIn(0, 300)
    }

    fun parseCoolantTempC(raw: String): Int? {
        val bytes = extractBytes(raw)
        if (bytes.size < 3 || bytes[0] != 0x41 || bytes[1] != 0x05) return null
        return bytes[2] - 40
    }

    fun parseEngineLoadPct(raw: String): Int? {
        val bytes = extractBytes(raw)
        if (bytes.size < 3 || bytes[0] != 0x41 || bytes[1] != 0x04) return null
        return ((bytes[2] * 100f) / 255f).toInt().coerceIn(0, 100)
    }

    fun parseThrottlePosPct(raw: String): Int? {
        val bytes = extractBytes(raw)
        if (bytes.size < 3 || bytes[0] != 0x41 || bytes[1] != 0x11) return null
        return ((bytes[2] * 100f) / 255f).toInt().coerceIn(0, 100)
    }

    fun parseIntakePressureKpa(raw: String): Int? {
        val bytes = extractBytes(raw)
        if (bytes.size < 3 || bytes[0] != 0x41 || bytes[1] != 0x0B) return null
        return bytes[2].coerceIn(0, 255)
    }

    fun parseShortTermFuelTrimPct(raw: String): Float? {
        val bytes = extractBytes(raw)
        if (bytes.size < 3 || bytes[0] != 0x41 || bytes[1] != 0x06) return null
        return ((bytes[2] - 128) * 100f / 128f)
    }

    fun parseBatteryVoltage(raw: String): Float? {
        if (isErrorOrEmptyResponse(raw)) return null
        // Caso venha do comando ATRV ("13.9V")
        val voltMatch = Regex("(\\d{1,2}\\.\\d{1,2})\\s*V?", RegexOption.IGNORE_CASE).find(raw)
        if (voltMatch != null && !raw.trim().startsWith("41")) {
            return voltMatch.groupValues[1].toFloatOrNull()
        }
        // Caso venha do PID 0142
        val bytes = extractBytes(raw)
        if (bytes.size >= 4 && bytes[0] == 0x41 && bytes[1] == 0x42) {
            return ((bytes[2] * 256) + bytes[3]) / 1000f
        }
        return null
    }

    /**
     * Decodifica códigos DTC retornados pelo Modo 03 ("43 03 01 01 71 00 00").
     */
    fun parseDtcCodes(raw: String): List<String> {
        if (isErrorOrEmptyResponse(raw)) return emptyList()
        val results = mutableSetOf<String>()

        val lines = raw.replace("\r", "\n")
            .split("\n")
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        for (line in lines) {
            val hexOnly = HEX_CLEAN_REGEX.replace(line, "")
            if (!hexOnly.startsWith("43")) continue
            val evenLength = hexOnly.length - (hexOnly.length % 2)
            val bytes = (0 until evenLength step 2).mapNotNull { i ->
                hexOnly.substring(i, i + 2).toIntOrNull(16)
            }
            if (bytes.isEmpty() || bytes[0] != 0x43) continue

            // Alguns adaptadores CAN incluem byte de contagem após 43 quando total de bytes restantes é ímpar
            val startIndex = if ((bytes.size - 1) % 2 != 0) 2 else 1
            var idx = startIndex
            while (idx + 1 < bytes.size) {
                val b1 = bytes[idx]
                val b2 = bytes[idx + 1]
                idx += 2
                if (b1 == 0 && b2 == 0) continue

                val prefix = when ((b1 ushr 6) and 0x03) {
                    0 -> 'P'
                    1 -> 'C'
                    2 -> 'B'
                    else -> 'U'
                }
                val secondDigit = (b1 ushr 4) and 0x03
                val thirdDigit = b1 and 0x0F
                val fourthDigit = (b2 ushr 4) and 0x0F
                val fifthDigit = b2 and 0x0F

                val code = buildString {
                    append(prefix)
                    append(secondDigit)
                    append(thirdDigit.toString(16).uppercase())
                    append(fourthDigit.toString(16).uppercase())
                    append(fifthDigit.toString(16).uppercase())
                }
                results.add(code)
            }
        }
        return results.toList()
    }
}
