# Frente FLEX-BLEND — detecção automática da mistura etanol/gasolina

## Fato e hipótese separados

`docs/research/ECU_PIDS_REAIS_20261210.md` mostra que a ECU deste carro **não anuncia PID modo 01 `0152`** (teor de etanol). Isso NÃO significa que ela não use um fator de combustível adaptado no software interno; significa que a **via SAE J1979 padrão não está disponível**. Não afirmar que existe sensor físico de etanol nem que o valor adaptado seja necessariamente um percentual real.

A ECU pode estimar composição por comportamento de combustão/sensor de oxigênio/adaptações ou aceitar diagnóstico proprietário com parâmetro de álcool, mas **não temos prova específica** deste EC5. Não usar STFT/LTFT (+53,1% em uma foto) como medição direta; trims podem refletir outros problemas, interpretações ou leitura errada.

## Programa de investigação

**E01 Identificação:** registrar identificações técnicas da ECU (sem VIN público), fabricante/família, software, ID de calibração e protocolo real; distinguir motor EC5 Flex de ME7.4.9/MM6KP/V34 etc. encontrados em documentação de outros Peugeot. Usar registros e `mode 09` quando já permitido, sem ampliar whitelist sem necessidade.

**E02 Fonte OEM:** buscar em arquivos do projeto, documentação pública e ferramenta tipo PSA Diagbox os nomes de parâmetros **teor de álcool aprendido / combustível adaptado / combustível reconhecido** no motor exato; conferir se a ferramenta **lê** esse parâmetro. Diagnóstico com opção `Writing of alcohol content` é uma função de **escrita**, não serve como prova de campo legível e deve ficar desativada.

**E03 Trace controlado:** se OEM mostrar um parâmetro legível, obter trace/mensagem de solicitação-resposta com protocolo, endereço e escala específicos **deste carro**, reproduzir em parser offline, comparar com valores indicados pelo software OEM. Só após isso considerar um cliente diagnóstico com whitelist nominal **somente leitura**, separado da comunicação KWP OBD padrão. Não criar menus `Enviar comando hexadecimal`, `ECU Raw`, scanners de serviços 0x21/0x22 sem especificação ou nenhuma rotina de programação.

**E04 Modelo matemático alternativo quando leitura não existir:** permitir entrada assistida de combustível abastecido e litros, com composição do líquido antes/depois. Fórmula de mistura volumétrica simplificada: `E_novo ≈ (E_antigo × L_remanescentes + E_abastecido × L_adicionados) / (L_remanescentes + L_adicionados)`, onde E é fração de etanol em volume, **apenas se E_antigo e volumes tiverem fonte**. Gasolina de bomba contém etanol; E30 é premissa do perfil atual, não medição de composição. Considerar combustível consumido desde a última atualização. Sem E_antigo confiável, preservar `DESCONHECIDO` e faixa de incerteza, não fabricar um percentual exato.

**E05 UX e impacto consumo:** distinguir `Mistura medida pela ECU` de `Mistura estimada pelos abastecimentos` e `Premissa informada pelo motorista`; usar origem para fórmula SpeedDensity, nunca promover estimativa de consumo a medida. O sistema pode ajudar com recalibração, mas não alterar parâmetros de injeção/ECU.

## Critérios de aceite

- Dado automático **só** se houver parâmetro proprietário documentado e comparação no carro ou em diagnóstico real.
- Após abastecimento, valor deve evoluir de forma coerente ao longo do tempo esperado; estacionário vs transiente não deve gerar saltos absurdos.
- Sempre mostrar status `DISPONIVEL_DIRETO`, `ESTIMADO_ABASTECIMENTOS`, `CONFIGURADO_USUARIO` ou `SEM_FONTE` e o carimbo/idade.
- Nenhum comando que escreva adaptação, apague DTC, modifique combustível reconhecido no módulo ou altere ECU.

**Entrega:** `docs/research/EC5_ETANOL_READOUT.md`, matriz de parâmetros e provas, DTO e testes de cálculo/fallback. Resultado válido também pode ser **"não descoberto; investigação concluída com fontes e limitações"** — não forçar solução fake.
