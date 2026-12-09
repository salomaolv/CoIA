package com.example.obd2

import com.example.data.local.SeverityLevel

enum class ObdTransportType(val labelPt: String) {
    NONE("Desconectado"),
    SIMULATOR("Simulador OBD2"),
    BLUETOOTH_CLASSIC("Bluetooth Classic (ELM327)"),
    BLUETOOTH_BLE("Bluetooth Low Energy (BLE)")
}

enum class SimulatorScenario(val labelPt: String, val subtitlePt: String) {
    URBAN_NORMAL("Uso urbano normal", "Motor aquecido (~90 °C), trocas suaves e consumo estável"),
    HIGHWAY_CRUISE("Estrada / Cruzeiro", "Velocidade constante (~100 km/h), rotação estável e boa eficiência"),
    COLD_START("Partida a frio", "Motor em aquecimento progressivo — comportamento normal de início"),
    OVERHEATING_WARNING("Alerta de superaquecimento", "Temperatura elevada (~109 °C) para testar alertas preventivos e críticos"),
    MISFIRE_DTC("Falha de ignição simulada (P0301)", "Simula código P0301 ativo para testar leitura de DTC e Copiloto"),
    LOW_BATTERY("Tensão baixa de bateria", "Simula alternador/bateria abaixo do ideal (~11,6 V)")
}

enum class ObdPid(
    val code: String,
    val labelPt: String,
    val unit: String,
    val isEssential: Boolean
) {
    RPM("010C", "Rotação (RPM)", "rpm", true),
    SPEED("010D", "Velocidade", "km/h", true),
    COOLANT_TEMP("0105", "Arrefecimento", "°C", true),
    ENGINE_LOAD("0104", "Carga do motor", "%", false),
    THROTTLE_POS("0111", "Posição do acelerador", "%", false),
    INTAKE_PRESSURE("010B", "Pressão do coletor (MAP)", "kPa", false),
    CONTROL_MODULE_VOLTAGE("0142", "Tensão elétrica", "V", true),
    SHORT_TERM_FUEL_TRIM("0106", "Ajuste de combustível (STFT)", "%", false)
}

data class ObdDeviceInfo(
    val name: String,
    val address: String,
    val transportType: ObdTransportType,
    val isPaired: Boolean = false,
    val rssi: Int? = null
)

sealed interface ObdConnectionState {
    data object Disconnected : ObdConnectionState
    data object Scanning : ObdConnectionState
    data class Connecting(val deviceName: String, val transportType: ObdTransportType) : ObdConnectionState
    data class InitializingProtocol(val deviceName: String) : ObdConnectionState
    data class Connected(
        val deviceName: String,
        val transportType: ObdTransportType,
        val protocolName: String,
        val isSimulated: Boolean,
        val supportedPidsCount: Int
    ) : ObdConnectionState
    data class Reconnecting(val deviceName: String, val attempt: Int) : ObdConnectionState
    data class Error(val message: String, val isRecoverable: Boolean = true) : ObdConnectionState
}

data class ObdLiveSnapshot(
    val timestamp: Long = System.currentTimeMillis(),
    val rpm: Int? = null,
    val speedKmh: Int? = null,
    val coolantTempC: Int? = null,
    val engineLoadPct: Int? = null,
    val throttlePosPct: Int? = null,
    val intakePressureKpa: Int? = null,
    val batteryVoltage: Float? = null,
    val shortTermFuelTrimPct: Float? = null,
    val supportedPids: Set<ObdPid> = emptySet(),
    val isSimulated: Boolean = false,
    val protocolName: String = "",
    val dataQualityNote: String = ""
)

data class DtcEntry(
    val code: String,
    val title: String,
    val simpleDescription: String,
    val technicalDescription: String,
    val possibleCauses: List<String>,
    val severity: SeverityLevel,
    val recommendedSteps: String,
    val limitationsNote: String = "Códigos OBD2 apontam o circuito ou sintoma monitorado pela central, não identificam isoladamente a peça defeituosa sem teste presencial."
)

object DtcKnowledgeBase {
    private val knownCodes: Map<String, DtcEntry> = mapOf(
        "P0300" to DtcEntry(
            code = "P0300",
            title = "Falha de ignição aleatória ou em múltiplos cilindros",
            simpleDescription = "O motor apresentou falhas de queima em mais de um cilindro, podendo causar trepidação, perda de força ou aumento de consumo.",
            technicalDescription = "Misfire aleatório detectado pelo sensor de rotação (CKP) acima do limiar da ECU.",
            possibleCauses = listOf(
                "Velas ou bobinas de ignição desgastadas",
                "Combustível adulterado ou de baixa qualidade",
                "Pressão insuficiente na linha de combustível ou bicos sujos",
                "Entrada falsa de ar no coletor de admissão"
            ),
            severity = SeverityLevel.ATTENTION,
            recommendedSteps = "Evite exigir alta rotação. Se a luz de injeção estiver piscando ou o carro trepidar forte, reduza a velocidade, pare em local seguro e procure uma oficina para evitar danos ao catalisador."
        ),
        "P0301" to DtcEntry(
            code = "P0301",
            title = "Falha de ignição detectada no Cilindro 1",
            simpleDescription = "Um dos cilindros do motor (Cilindro 1) falhou na queima de combustível. Isso pode deixar o carro mais fraco ou vibrando.",
            technicalDescription = "Taxa de misfire no cilindro 1 excedeu o limite calibrado na estratégia de monitoramento da ECU.",
            possibleCauses = listOf(
                "Vela de ignição do cilindro 1 gasta ou carbonizada",
                "Bobina ou cabo de ignição com falha intermitente",
                "Injetor de combustível entupido ou com vazamento",
                "Baixa compressão mecânica no cilindro 1 (menos comum)"
            ),
            severity = SeverityLevel.ATTENTION,
            recommendedSteps = "Observe se há vibração em marcha lenta ou perda de potência. Caso a luz de injeção pisque continuamente, interrompa a condução em local seguro. Agende inspeção mecânica para testar vela, bobina e bico."
        ),
        "P0171" to DtcEntry(
            code = "P0171",
            title = "Mistura pobre no Banco 1 (excesso de ar / falta de combustível)",
            simpleDescription = "A central percebeu que está entrando mais ar ou menos combustível do que o esperado na mistura do motor.",
            technicalDescription = "Correção de combustível de curto/longo prazo (STFT/LTFT) atingiu o limite positivo de enriquecimento no Banco 1.",
            possibleCauses = listOf(
                "Mangueira de vácuo ou junta de admissão com entrada de ar falsa",
                "Sensor MAF/MAP sujo ou com leitura imprecisa",
                "Filtro de combustível obstruído ou bomba fraca",
                "Bicos injetores com vazão reduzida"
            ),
            severity = SeverityLevel.PREVENTIVE,
            recommendedSteps = "Não costuma exigir parada imediata se o carro roda normalmente, mas deve ser avaliado em oficina para evitar superaquecimento da câmara e perda de eficiência."
        ),
        "P0128" to DtcEntry(
            code = "P0128",
            title = "Temperatura do motor abaixo do esperado",
            simpleDescription = "O motor está demorando mais que o normal para atingir a temperatura ideal de trabalho.",
            technicalDescription = "Temperatura do líquido de arrefecimento (ECT) não atingiu o limiar termostático dentro do tempo previsto após a partida.",
            possibleCauses = listOf(
                "Válvula termostática travada aberta",
                "Sensor de temperatura (ECT) descalibrado",
                "Nível baixo de fluido de arrefecimento"
            ),
            severity = SeverityLevel.PREVENTIVE,
            recommendedSteps = "Verifique visualmente o nível do reservatório com o motor frio. Agende verificação da válvula termostática, pois rodar frio aumenta desgaste e consumo."
        ),
        "P0420" to DtcEntry(
            code = "P0420",
            title = "Eficiência do catalisador abaixo do limite (Banco 1)",
            simpleDescription = "O sistema que filtra os gases do escapamento não está operando com a eficiência esperada.",
            technicalDescription = "Oscilação da sonda lambda pós-catalisador aproximou-se da sonda pré-catalisador.",
            possibleCauses = listOf(
                "Catalisador desgastado pelo tempo ou por falhas antigas de ignição",
                "Sonda lambda secundária com resposta lenta",
                "Vazamento no escapamento antes da segunda sonda",
                "Uso recorrente de combustível fora de especificação"
            ),
            severity = SeverityLevel.PREVENTIVE,
            recommendedSteps = "Acompanhe o consumo e verifique possíveis vazamentos no escapamento. Planeje revisão para checar sondas e catalisador antes da próxima inspeção."
        ),
        "P0115" to DtcEntry(
            code = "P0115",
            title = "Falha no circuito do sensor de temperatura do motor",
            simpleDescription = "A central perdeu ou recebeu sinal fora do padrão do sensor que mede o calor do motor.",
            technicalDescription = "Tensão fora da faixa esperada no circuito do sensor ECT (Engine Coolant Temperature).",
            possibleCauses = listOf(
                "Conector solto ou oxidado no sensor de temperatura",
                "Fiação rompida ou em curto",
                "Sensor de temperatura defeituoso"
            ),
            severity = SeverityLevel.CRITICAL,
            recommendedSteps = "Como a leitura de temperatura pode ficar comprometida, evite viagens longas e verifique imediatamente se há superaquecimento ou vazamento de líquido com o motor frio."
        ),
        "P0562" to DtcEntry(
            code = "P0562",
            title = "Tensão baixa do sistema elétrico",
            simpleDescription = "A bateria ou o alternador não está mantendo a voltagem mínima esperada para os módulos do carro.",
            technicalDescription = "Tensão de alimentação da ECU caiu abaixo do limite operacional durante o funcionamento.",
            possibleCauses = listOf(
                "Bateria no fim da vida útil ou descarregada",
                "Alternador com carga insuficiente ou correia frouxa",
                "Terminais da bateria frouxos ou oxidados"
            ),
            severity = SeverityLevel.ATTENTION,
            recommendedSteps = "Evite desligar o veículo em locais inseguros caso haja risco de não dar nova partida. Faça teste de bateria e alternador assim que possível."
        ),
        "U0100" to DtcEntry(
            code = "U0100",
            title = "Perda de comunicação com o módulo do motor (ECM/PCM)",
            simpleDescription = "Houve falha na troca de mensagens entre os módulos eletrônicos do veículo ou com o leitor OBD2.",
            technicalDescription = "Timeout de barramento CAN ao tentar receber quadros do módulo ECM/PCM.",
            possibleCauses = listOf(
                "Mau contato no conector OBD2 ou adaptador incompatível",
                "Oscilação brusca na bateria",
                "Falha intermitente de chicote ou rede CAN"
            ),
            severity = SeverityLevel.ATTENTION,
            recommendedSteps = "Confira se o adaptador OBD2 está bem encaixado. Se luzes de alerta permanecerem acesas no painel ou o motor falhar, procure assistência especializada."
        )
    )

    fun lookup(code: String): DtcEntry {
        val normalized = code.trim().uppercase()
        knownCodes[normalized]?.let { return it }

        val systemGroup = when (normalized.firstOrNull()) {
            'P' -> "Powertrain (Motor e Transmissão)"
            'C' -> "Chassi (Freios, Direção, Suspensão)"
            'B' -> "Carroceria (Conforto, Painel, Airbag)"
            'U' -> "Rede de Comunicação (CAN / Módulos)"
            else -> "Sistema veicular"
        }

        val severity = if (normalized.startsWith("P0") || normalized.startsWith("U0")) {
            SeverityLevel.ATTENTION
        } else {
            SeverityLevel.INFO
        }

        return DtcEntry(
            code = normalized,
            title = "Código registrado em $systemGroup ($normalized)",
            simpleDescription = "A central eletrônica registrou o código $normalized neste sistema. Códigos específicos de fabricante podem exigir tabela técnica da montadora.",
            technicalDescription = "DTC padrão/específico $normalized lido via Modo 03 OBD-II ($systemGroup).",
            possibleCauses = listOf(
                "Sensor ou atuador associado ao subsistema fora da faixa esperada",
                "Mau contato elétrico ou conector oxidado",
                "Código específico da montadora que requer scanner avançado"
            ),
            severity = severity,
            recommendedSteps = "Consulte o Copiloto informando os sintomas percebidos (ruído, luz no painel, perda de força) e agende verificação com scanner profissional se o alerta persistir."
        )
    }
}
