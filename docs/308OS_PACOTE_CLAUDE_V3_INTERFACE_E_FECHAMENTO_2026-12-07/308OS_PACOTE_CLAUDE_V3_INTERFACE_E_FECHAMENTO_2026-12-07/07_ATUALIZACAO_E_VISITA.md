# Atualização e próxima visita — V3

Este documento orienta a produção do roteiro final pelo Claude. Não é uma ordem para acessar a central durante a rodada offline. O procedimento final deve trazer caminhos, ferramentas e comandos já ensaiados, sem `...` no caminho crítico.

## 1. Separar quatro estados

1. **Código corrigido offline:** regressões relevantes passaram.
2. **Candidato gerado:** APK real identificado e preservado.
3. **Instalação apta:** versão instalada conhecida, método de backup aplicável e operações autorizadas verificadas.
4. **Validado no carro:** ensaios físicos efetivamente feitos.

Um CI verde ou um APK pronto não substitui os estados 3/4. A ausência da central não impede terminar 1/2. Se o backup da primeira atualização estiver bloqueado, o relato deve apontar esse bloqueio operacional e mostrar o procedimento preparado. A conclusão da engenharia offline de V3-02, com ensaio, procedimento e condição restante documentados, libera sua dependência para a revisão V3-14; a instalação continua bloqueada até cumprir a condição.

## 2. Referências a preservar

| Referência | Identidade documentada |
|---|---|
| Instalada esperada | 0.6.6-alpha vc27; confirmar no aparelho |
| APK vc27 | `backups/apk/27_launcher_50171e1f71b2.apk` |
| SHA vc27 | `50171e1f71b2caff9bc3f6ca4a6fef53d3100b13690836192a4adf70e440c02b` |
| Candidato vc28 | 0.7.0-alpha, não instalado segundo registros; preservar arquivo existente |
| Candidato vc29 | 0.7.1-alpha, código `8df4afde2146a6eccdc698cade3b628c9d500fac`, não instalado segundo registros |
| APK vc29 | `backups/apk/29_launcher_bfab75576968.apk` |
| SHA vc29 | `bfab7557696832e72d3299178a7928dd477539015d68694a26643283341849d3` |
| Assinante documentado | `7b38b249a5eca4351a00e3dd94ab6513a80bc0beae6cd6fec02b1d71239eb681` |

Esses hashes foram lidos dos registros, não recalculados nesta preparação. O Claude deve conferir os binários locais antes de qualquer uso. APKs `-Pemu` e repacks de ensaio não entram nesta tabela como artefatos de campo.

## 3. Trabalho obrigatório antes da visita — V3-02

### 3.1 Identificar capacidade, não adivinhar pelo nome da versão

O PREPARE das vc27/vc28 libera recursos e marca reinício, mas não produz backup de viagens nem drena a fila SQLite. O atual exige `trip_*` que só foram acrescentados depois. A verificação deve ter ramo explícito de **legado sem capacidade** e ramo de **backup nativo disponível**, com formato/versão reconhecidos e prova dos arquivos. `VersionCode>=29` é uma pista, não substituto da evidência de capacidade em um APK modificado.

No ramo legado, ausência de `trip_*` significa backup indisponível por aquele mecanismo. Pode-se registrar liberação AA/OBD separadamente, mas o gate da instalação só fecha quando um método independente realmente produzir snapshot consistente antes de instalar.

### 3.2 Produzir o procedimento de primeira atualização

C1 deve comparar o APK legado e as guardas/autorizações existentes, construir o procedimento concreto mais restrito e ensaiá-lo numa instalação legada de laboratório. O procedimento precisa identificar:

- como impedir novas escritas e comprovar o estado dos escritores;
- qual último commit durável é preservado e qual informação ainda só em memória não tem garantia;
- quais arquivos formam o snapshot (incluindo WAL/SHM quando aplicável);
- como extrair e verificar sem alterar o único conjunto de evidência;
- como cancelar com estado conhecido e como recuperar numa cópia descartável;
- quais comandos são permitidos hoje e qual operação específica, se alguma, ainda depende de autorização.

Não foi encontrado um caminho completo já implementado e permitido para interromper os escritores na central legada. `allowBackup=false` impede assumir `adb backup`; cópia sequencial do DB vivo não é snapshot comprovado. A guarda examinada não libera `run-as`, `sqlite3`, `su`, `force-stop`, `kill` ou shell arbitrário. Antes de pedir algo, verificar se uma autorização persistida já cobre exatamente a operação e o contexto. Se não cobrir, apresentar a proposta ensaiada e citar a regra de origem; não pedir um aval genérico.

Não instalar primeiro um APK ponte/candidato para então obter a capacidade de backup. Não criar `--unsafe`, usar adb direto para contornar uma negação ou afrouxar o verificador para aceitar campos ausentes. Um procedimento que dependa de nova autorização fica **pronto para revisão**, com instalação **bloqueada** até a condição ser resolvida.

### 3.3 Backup nativo

Em versão com capacidade comprovada, exigir todos os campos semânticos do contrato atual (`aa`, `usb`, `audio`, `obd`, `trip_backup`, `trip_integrity`, `trip_queue`, `trip_coherent`) e os identificadores da cópia/manifesto. Resposta parcial, timeout ou não confirmado não é liberação.

O receiver tem orçamento total de 20 s na base. O timeout do comando no PC deve exceder esse teto e overhead; **30 s é o ponto inicial a ensaiar**, não medição física. Transferência do arquivo usa timeout próprio ajustado ao tamanho; o mínimo de 15 s do roteiro antigo não deve ser confundido com o orçamento do PREPARE inteiro.

Validar caminho exato, arquivo e manifesto, SHA, integridade e IDs/contagens/trechos. Guardar os arquivos originais intactos. Se o SQLite precisar ler WAL para abrir o conjunto, trabalhar em uma cópia de verificação: não modificar o único backup ao abrir/fechar a conexão no PC.

## 4. Roteiro final a entregar pelo Claude

Criar `docs/testing/PRIMEIRA_ATUALIZACAO_LEGADA.md` e `docs/testing/VISITA_INTERFACE_E_CONFIABILIDADE_V3.md`, com a versão real do novo candidato. A sequência é:

1. Confirmar sessão de campo autorizada, veículo parado e serial explícito. Aplicar o runbook vigente; não reabrir permissões já concedidas sem necessidade.
2. Registrar modelo/firmware, versão/pacote/assinante, estado inicial da UI, Trip A/B e viagem atual. Manter os dados pessoais nos arquivos locais apropriados.
3. Selecionar o ramo de atualização pela capacidade real.
4. Preparar/liberar recursos, obter backup consistente **antes** da instalação, verificar e ensaiar recuperação conforme o método aplicável.
5. Se qualquer premissa falhar, cancelar a preparação quando suportado, preservar evidências e interromper somente a instalação. Nenhum comando improvisado.
6. Instalar o APK de campo verificado, sem desinstalar o app para contornar assinatura. Conferir versão, pacote, HOME quando aplicável e crash log.
7. Conferir histórico, IDs, viagem aberta/retomada, preferências, perfis, temas, atalhos e qualidade legada. Abrir uma tela não pode criar ou encerrar viagem por si só.
8. Executar os ensaios físicos abaixo, com resultados independentes por caso.

O roteiro final deve ter comandos reais para os verificadores e seus códigos de saída. Campo com caminho, serial ou versão a preencher é aceitável quando é dado da sessão; algoritmo substituído por pseudocódigo não é.

## 5. Visita: roteiro enxuto e reaproveitamento da V2

| Ordem | Ensaio com o carro parado, salvo indicado | O que registrar |
|---|---|---|
| F-01 | Home, Viagens, Original A/B, Ajustes e Som | legibilidade física, navegação, tema/perfil, qualidade/ausência; nenhum reset involuntário |
| F-02 | Android Auto na mesma sessão USB | conectar na preferência escolhida; minimizado→dividido→invertido→cheio→minimizado; bordas/toques; áudio continua ao minimizar |
| F-03 | Ré/chamada e retomada | razões nas duas ordens, uma terminando enquanto outra continua, bloqueio visível; silêncio/retomada observados, sem depender só do texto |
| F-04 | Som por fonte | AA, player, BT e FM; mesmo trecho/volume quando comparável; estado de processamento, controle nativo, referência/restauração e efeito percebido separados |
| F-05 | Painel original e visor superior | activity/menu efetivo, foto e retorno; distinguir hora Android da hora do visor; nenhum menu de fábrica ou protocolo inventado |
| F-06 | CAN/TripInfo | sonda e idade; tela NWD fechada/aberta; cache vs aquisição; publicação não é barramento; nenhum TX ativo |
| F-07 | OBD | três conexões independentes com janela elegível; `obd_goals.py` e proveniência; ausência de amostra = inconclusivo |
| F-08 | Volante | observação passiva por fonte e efeito nativo; mapa de produção continua sem ações novas |
| F-09 | Trajeto normal, coleta passiva já preparada | Minha viagem e Trip A no mesmo intervalo, retenção/ausência/consumo parcial; sem interagir com o app durante condução |

Reaproveitar os critérios de campo V2 que continuam válidos, especialmente metas OBD, janelas, perfis e formato de captura. Não repetir uma pesquisa de protocolos para realizar a visita. O perfil OBD de carga mínima continua desligado até suas pré-condições e ativação serem objeto de etapa própria. O exportador de volante que só existe como formato não deve ser anunciado como botão pronto; usar o roteiro passivo disponível.

Cada caso termina em aprovado/reprovado/inconclusivo/não executado. Anotar versão, APK/hash, perfil, proveniência, início/fim, fonte e condição real. Uma razão de suspensão no log não prova ausência de som; uma captura estática não prova continuidade da sessão AA.

## 6. Retorno e proteção do histórico

Mesmo assinante e APK debuggable podem permitir downgrade com `install -r -d`, sujeito à confirmação real. Isso não promete retorno sem perda: a vc27 pode abrir o esquema aditivo, mas seu `REPLACE` pode apagar metadados novos das linhas regravadas. Separar **retorno do aplicativo** de **restauração do banco**.

Antes de voltar, preservar também o estado posterior à atualização, quando possível pelo método validado. Não restaurar sobre o único banco real como primeiro ensaio. Recuperação é testada em cópia no laboratório, com originais e manifestos conservados. Qualquer restauração física deve seguir as autorizações aplicáveis e o procedimento concreto validado; sua ausência é registrada, não contornada.

## 7. Formato do encerramento

O Claude deve dizer, de modo simples:

- versão/commit/arquivo/hash do candidato real;
- o que mudou na interface e nas garantias de dados;
- quais testes, capturas e revisão foram executados no SHA final;
- se a primeira instalação está apta ou qual condição concreta a bloqueia;
- quais observações continuam pendentes do carro;
- como retomar de onde parou.

Não chamar o produto de validado no carro porque os testes offline passaram. Não parar de trabalhar em UI ou testes por causa do bloqueio de primeira atualização. Essa distinção permite entregar o avanço útil sem esconder a condição de instalação.
