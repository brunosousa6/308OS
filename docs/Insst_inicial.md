308 OS — Desenvolvimento autônomo sem conexão com a central

1. Contexto e objetivo

Estamos desenvolvendo um sistema operacional personalizado para a central multimídia Android de um Peugeot 308 branco, ano 2015.

O projeto se chama 308 OS.

Nosso objetivo não é simplesmente desenvolver um launcher. Queremos desenvolver uma Custom ROM, com identidade visual própria, otimizações de desempenho, funcionalidades automotivas integradas e, preferencialmente, uma versão mais recente do Android.

O resultado final deverá ser um firmware próprio, instalável e recuperável.

Neste momento, a central multimídia está indisponível. Não tente estabelecer conexão com ela. Utilize as informações já coletadas e avance autonomamente em todas as atividades que independem do hardware físico.

2. Informações disponíveis

Diretório principal do projeto:

C:\308OS

Leia todos os arquivos existentes nesse diretório, especialmente diagnostico_inicial.md.

Hardware identificado:

Modelo: QUAD-CORE T3 K2001-NWD.

SoC: Allwinner T3.

Hardware: sun8iw11p1.

Arquitetura: ARMv7, 32 bits.

Processador: quad-core.

RAM: 2 GB.

Armazenamento: aproximadamente 32 GB.

Android atual: 7.1.1.

API: 25.

Firmware: K2001N_LTDZ_S212101.20230220.092923.

Resolução: 1024 x 600.

Densidade: 160 dpi.

Wi-Fi: XRadio XR829.

ADB com root confirmado.

Build assinada com test-keys.

ro.debuggable=1.

Serviços proprietários NWD.

MCU e CAN Bus integrados.

Último IP conhecido: 10.218.76.34.

Não considere o IP necessariamente válido na próxima conexão.

3. Modo de trabalho autônomo

Trabalhe em modo esteira, mantendo continuidade entre as tarefas.

Crie um backlog completo.

Execute as atividades em ordem de prioridade.

Atualize o progresso conforme concluir cada atividade.

Pesquise documentação técnica, fóruns e repositórios.

Instale ferramentas locais necessárias, desde que provenientes de fontes confiáveis e sem alterações destrutivas.

Desenvolva scripts e execute testes locais.

Utilize dados simulados quando depender da central.

Documente todas as decisões técnicas.

Não interrompa o desenvolvimento por questões que possam ser resolvidas posteriormente.

Registre bloqueios de hardware e passe para a próxima atividade independente.

Faça commits locais ao concluir etapas relevantes.

Não publique backups, credenciais ou arquivos proprietários em repositórios públicos.

Solicite autorização apenas quando houver necessidade de uma ação destrutiva, acesso externo autenticado, custo financeiro ou intervenção física.

Não fique apenas produzindo documentação e propostas. Sempre que possível, implemente ferramentas, componentes, scripts e protótipos funcionais.

4. Pesquisa aprofundada de firmware

Investigue extensivamente as seguintes plataformas e famílias:

Allwinner T3.

sun8iw11p1.

K2001.

K2001N.

K2001O.

K2001Q.

K2001-NWD.

K2001N_LTDZ_S212101.

Firmwares NWD e suas variantes.

Custom ROMs para centrais automotivas Allwinner.

Pesquise em:

GitHub.

XDA Developers.

4PDA.

Comunidades Android automotivas.

Linux Sunxi.

Repositórios AOSP.

Repositórios LineageOS.

Fóruns especializados em centrais multimídia.

Comunidades brasileiras e internacionais.

Procure especificamente:

Firmware original da central.

Firmwares de recuperação.

Imagens completas de armazenamento.

Pacotes update.zip.

Arquivos update.script.

Firmware mais recente realmente compatível.

Código-fonte do kernel.

Board Support Package (BSP).

Device Trees.

Drivers proprietários.

Ferramentas de extração e reconstrução.

Procedimentos documentados de recuperação de centrais inutilizadas.

Crie um catálogo de firmwares encontrados com:

URL original.

Fabricante.

Modelo.

Data.

Versão anunciada do Android.

Versão real ou API, quando verificável.

Processador.

Compatibilidade de placa.

Compatibilidade de MCU.

Resolução.

Formato de instalação.

Evidências de funcionamento.

Riscos.

Checksum, quando disponível.

Grau de confiança.

Status de compatibilidade com nossa central.

Não considere um firmware compatível apenas por possuir o mesmo processador.

Não confunda firmwares com versões de Android adulteradas visualmente com atualizações reais.

Classifique todas as conclusões em confirmadas, prováveis ou não verificadas.

5. Investigação de atualização real do Android

Avalie a viabilidade técnica das seguintes versões:

Android 7.1.1.

Android 8.1.

Android 9.

Android 10.

Android 11.

Android 12.

Android 13.

Android 14.

Versões posteriores, se houver suporte comprovado.

Para cada versão, investigue:

Suporte ARMv7 de 32 bits.

Compatibilidade com o kernel.

Requisitos mínimos de memória.

Compatibilidade com os drivers Allwinner.

GPU e aceleração gráfica.

Hardware Composer.

Decodificação de vídeo por hardware.

Audio HAL.

Bluetooth HAL.

Wi-Fi HAL.

Compatibilidade com bibliotecas proprietárias NWD.

Comunicação MCU.

Comunicação CAN Bus.

Gerenciamento de energia.

Requisitos de armazenamento.

Compatibilidade com aplicativos atuais.

Segurança.

Não descarte automaticamente versões recentes, mas não presuma que sejam viáveis.

Compare quatro estratégias:

A. Custom ROM baseada no firmware original.

B. Portabilidade de firmware mais recente de hardware comprovadamente compatível.

C. Compilação de AOSP personalizado utilizando BSP e drivers disponíveis.

D. Manutenção do Android original com substituição profunda de seus componentes de interface e serviços.

Nossa prioridade é alcançar a versão real mais recente do Android que consiga preservar as funcionalidades automotivas.

Crie uma matriz de decisão técnica.

6. Laboratório de firmware local

Prepare um laboratório de engenharia reversa no Windows.

Avalie a necessidade de utilizar WSL2 com Ubuntu para ferramentas Linux.

Verifique e prepare, quando aplicável:

Git.

Python.

Java JDK.

Android SDK.

Android NDK.

ADB.

APKTool.

JADX.

7-Zip.

Ghidra.

Binwalk.

Device Tree Compiler.

Android Image Kitchen.

simg2img.

img2simg.

unpackbootimg.

mkbootimg.

Ferramentas ext4.

Ferramentas de assinatura de APK.

Ferramentas de assinatura de imagens.

Sunxi Tools.

PhoenixSuit.

PhoenixCard.

Ferramentas de unpack/repack de firmware Allwinner.

Valide a procedência e a licença das ferramentas.

Não instale executáveis desconhecidos de fóruns sem verificação adequada.

Crie um script:

tools/setup_environment.ps1

Esse script deverá:

Verificar dependências.

Informar versões instaladas.

Identificar dependências ausentes.

Preparar a estrutura de diretórios.

Instalar automaticamente dependências confiáveis quando possível.

Gerar um relatório do ambiente.

Poder ser executado novamente sem duplicar instalações.

7. Desenvolvimento de ferramentas próprias

Crie uma ferramenta local denominada 308 OS Toolkit.

Preferencialmente utilize Python como backend, com uma interface gráfica leve ou interface web local.

A ferramenta deverá possuir os seguintes módulos:

Device Manager

Identificar dispositivos ADB.

Permitir informar o IP manualmente.

Verificar conectividade.

Identificar automaticamente o modelo da central.

Verificar permissões root.

Coletar propriedades do Android.

Exibir informações do hardware.

Device Inspector

Mapear partições.

Identificar kernel.

Identificar bootloader.

Identificar recovery.

Listar aplicativos.

Listar serviços.

Listar drivers.

Listar bibliotecas.

Identificar interfaces de comunicação.

Identificar configurações de segurança.

Backup Manager

Extrair partições autorizadas.

Extrair APKs do sistema.

Extrair bibliotecas.

Extrair arquivos de configuração.

Registrar tamanho e checksum SHA-256.

Detectar arquivos incompletos.

Permitir retomada ou repetição segura de transferências.

Registrar logs.

Validar integridade dos backups.

Não automatize a coleta indiscriminada de informações pessoais.

Firmware Explorer

Abrir pacotes de firmware.

Identificar formatos.

Extrair arquivos.

Navegar pela estrutura.

Identificar versão do Android.

Identificar propriedades de build.

Inspecionar aplicativos.

Comparar bibliotecas.

Comparar firmwares.

Identificar diferenças entre imagens.

ROM Builder

Prepare inicialmente a arquitetura deste módulo para permitir:

Selecionar firmware base.

Adicionar aplicativos.

Remover aplicativos comprovadamente dispensáveis.

Alterar animação de inicialização.

Adicionar identidade visual.

Modificar configurações.

Adicionar serviços próprios.

Gerar manifesto das alterações.

Reconstruir imagens.

Validar imagens geradas.

As funcionalidades dependentes de formatos ainda desconhecidos deverão permanecer experimentais ou bloqueadas até validação.

Recovery Manager

Prepare a estrutura para:

Catalogar backups.

Validar imagens.

Identificar procedimentos de recuperação.

Comparar firmware com o hardware.

Gerar instruções de recuperação.

Não implemente execução automática de flash nesta fase.

Simulation Mode

Como a central está indisponível, toda a ferramenta deverá possuir um modo de simulação.

Utilize as informações do diagnóstico inicial para simular o dispositivo.

Crie fixtures, arquivos de exemplo e testes automatizados.

Deixe visualmente explícito quando os dados forem simulados.

8. Preparação de scripts para a próxima conexão

Desenvolva e teste localmente os seguintes scripts:

scripts/01_connect.ps1

scripts/02_collect_hardware.ps1

scripts/03_map_partitions.ps1

scripts/04_collect_system_apps.ps1

scripts/05_collect_vendor_files.ps1

scripts/06_analyze_kernel.ps1

scripts/07_backup_partitions.ps1

scripts/08_verify_backups.ps1

scripts/09_generate_report.ps1

scripts/run_diagnostics.ps1

Os scripts deverão incluir:

Tratamento de erros.

Timeout.

Reconexão ADB quando apropriado.

Logs detalhados.

Validação de entradas.

Identificação automática de partições.

Verificação de espaço disponível.

Validação de checksums.

Modo de simulação.

Modo dry-run.

Proteção contra comandos destrutivos.

Não utilize nomes de partições ou endereços de memória presumidos.

Para arquivos binários, utilize métodos de transferência que preservem os bytes originais.

O script principal deverá oferecer uma sequência automatizada de diagnóstico e coleta, permitindo que, quando a central estiver disponível novamente, seja possível realizar a maior parte do levantamento com poucos comandos.

A extração integral de partições deverá exigir autorização explícita e validação prévia do mapa de armazenamento.

9. Engenharia reversa dos serviços NWD

Pesquise informações sobre os seguintes pacotes:

com.nwd.kernel

com.nwd.mycar

com.nwd.can.setting

com.nwd.can.help

com.nwd.audioset

com.nwd.radio

com.nwd.radio.service

com.nwd.bt.music

com.nwd.android.phone

com.nwd.backcar

com.nwd.setting.service

com.nwd.factory.setting

com.nwd.whole.machine

com.android.car.setting

Caso encontre APKs comprovadamente relacionados à plataforma, analise-os localmente sem instalá-los na central.

Investigue:

Android Intents.

Broadcasts.

Serviços Binder.

Interfaces AIDL.

Bibliotecas JNI.

Comunicação serial.

Protocolos MCU.

Dados CAN Bus.

Controle de áudio.

Controle de iluminação.

Gerenciamento de energia.

Eventos dos comandos do volante.

Acionamento da câmera de ré.

Prepare uma ferramenta para inspecionar os APKs originais assim que forem extraídos.

O objetivo é criar uma camada própria de abstração chamada 308 Vehicle API, permitindo que o nosso sistema utilize os recursos automotivos sem depender visualmente dos aplicativos originais.

Inicialmente, implemente interfaces e adaptadores simulados.

Não invente protocolos NWD ou mensagens CAN como se fossem reais.

10. Arquitetura do 308 OS

Desenvolva uma arquitetura modular contemplando:

308 System

Inicialização.

Configuração do sistema.

Gerenciamento de serviços.

Atualizações.

Diagnóstico.

Monitoramento de desempenho.

308 Shell

Interface principal.

Tela inicial.

Barra de status.

Central de notificações.

Menu de aplicativos.

Configurações rápidas.

Gerenciamento de janelas.

Modo claro e escuro.

308 Vehicle

Computador de bordo.

Integração CAN.

Integração OBD-II.

Informações do veículo.

Consumo.

Autonomia.

Temperaturas.

RPM.

Velocidade.

Alertas.

Portas.

Informações disponíveis através da central.

308 Audio

Equalizador avançado.

Balance.

Fader.

Presets.

Controle de graves e agudos.

Loudness.

Integração com DSP, se disponível.

Integração com o sistema de áudio existente.

Avaliação do ViPER4Android.

308 Connect

Android Auto com fio.

Android Auto sem fio.

Bluetooth.

Wi-Fi.

Integração com smartphone.

Integração com Headunit Reloaded.

Avaliação de receptores Android Auto alternativos.

308 Media

Spotify.

Rádio FM.

Música local.

Bluetooth Audio.

Informações de reprodução.

Capas de álbuns.

Controles de mídia.

308 Navigation

Google Maps.

Waze.

Navegação offline.

Integração com Android Auto.

Navegação em tela dividida, quando tecnicamente possível.

A arquitetura deverá permitir aproveitar os componentes desenvolvidos tanto no Android original quanto em uma futura Custom ROM.

11. Desenvolvimento da interface

Comece a desenvolver uma interface funcional, e não apenas imagens conceituais.

Diretrizes:

Resolução alvo: 1024 x 600.

Layout horizontal.

Visual moderno e limpo.

Inspirado nas interfaces automotivas atuais.

Identidade visual própria do 308 OS.

Representação do Peugeot 308 branco 2015.

Prioridade para desempenho.

Botões grandes.

Poucas interações necessárias.

Boa legibilidade sob luz solar.

Modo noturno.

Animações leves.

Evitar distrações durante a condução.

Desenvolva as seguintes telas:

Home.

Computador de bordo.

Navegação.

Música.

Equalizador.

Android Auto.

Configurações.

Diagnóstico do veículo.

Tela de inicialização.

Central de notificações.

Configurações rápidas.

Tela dividida com navegação, música e informações do veículo.

Implemente dados simulados realistas.

Crie uma abstração para substituir futuramente os dados simulados pelas informações reais do veículo.

Priorize componentes Android nativos, evitando tecnologias que consumam muita memória.

O primeiro APK deverá ser compatível com Android 7.1.1, ARMv7 e API 25.

Não dependa exclusivamente de APIs recentes do Android.

A interface deve ser modular para permitir sua integração futura como launcher, aplicativo de sistema ou componente de uma ROM personalizada.

12. Ambiente de testes

Prepare um ambiente de testes Android local.

Avalie:

Android Emulator.

Imagens Android 7.1.1.

Imagens de versões posteriores.

Configuração de resolução 1024 x 600.

Densidade 160 dpi.

Limitação de memória em aproximadamente 2 GB.

Testes de inicialização.

Testes de navegação.

Testes de consumo de memória.

Testes de interface.

Testes de compatibilidade entre versões.

Se não houver imagem ARMv7 utilizável no emulador, utilize uma alternativa compatível para testar a interface e documente a limitação.

Não confunda a execução no emulador com comprovação de compatibilidade com os drivers reais da central.

13. Estrutura do repositório

Organize o projeto:

C:\308OS
├── README.md
├── CLAUDE.md
├── ROADMAP.md
├── TASKS.md
├── CHANGELOG.md
├── .gitignore
├── docs/
│   ├── hardware/
│   ├── firmware/
│   ├── architecture/
│   ├── recovery/
│   └── research/
├── diagnostics/
├── firmware/
│   ├── original/
│   ├── downloaded/
│   ├── extracted/
│   ├── modified/
│   └── builds/
├── backups/
├── toolkit/
├── tools/
├── scripts/
├── android/
├── vehicle-api/
├── assets/
├── simulation/
├── tests/
└── recovery/

Adapte a estrutura existente sem apagar arquivos importantes.

Configure o Git corretamente.

Exclua do versionamento backups, credenciais, imagens proprietárias, dados pessoais e arquivos binários volumosos.

14. Documentação obrigatória

Produza e mantenha atualizados:

HARDWARE.md

FIRMWARE_CATALOG.md

FIRMWARE_RESEARCH.md

ANDROID_COMPATIBILITY.md

ANDROID_UPGRADE.md

BSP_RESEARCH.md

KERNEL_RESEARCH.md

NWD_REVERSE_ENGINEERING.md

VEHICLE_API.md

ARCHITECTURE.md

BACKUP_PLAN.md

RECOVERY_PLAN.md

ROM_BUILD_PLAN.md

ANDROID_AUTO.md

AUDIO_SYSTEM.md

PERFORMANCE.md

SECURITY.md

TEST_PLAN.md

ROADMAP.md

NEXT_CONNECTION.md

Cada documento de pesquisa deverá conter fontes, evidências, conclusões e pendências.

O arquivo NEXT_CONNECTION.md deverá conter exatamente as atividades que precisaremos executar quando voltarmos a ter acesso físico à central.

15. Segurança e preservação do hardware

Regras obrigatórias:

Não tentar conectar à central nesta fase.

Não modificar partições reais.

Não executar flash.

Não executar erase.

Não executar format.

Não atualizar MCU.

Não desbloquear bootloader.

Não desabilitar mecanismos de segurança.

Não instalar firmware desconhecido.

Não tratar informações simuladas como reais.

Não considerar acesso root como garantia de possibilidade de recuperação.

Não assumir compatibilidade entre placas diferentes.

Não desenvolver alterações que interfiram diretamente em sistemas críticos do veículo.

As funcionalidades do computador de bordo deverão ser inicialmente somente de leitura.

Devemos preservar câmera de ré, comandos do volante, rádio, áudio, Bluetooth, GPS, CAN Bus e gerenciamento de energia.

Nenhum firmware poderá ser considerado pronto para instalação sem um procedimento de recuperação comprovado.

16. Entregáveis esperados desta fase

Ao concluir todas as atividades possíveis sem a central, devemos possuir:

Pesquisa aprofundada de firmware.

Catálogo de firmwares candidatos.

Matriz de compatibilidade de versões do Android.

Estratégia técnica para construir nossa Custom ROM.

Ambiente de desenvolvimento preparado.

Ferramenta 308 OS Toolkit funcional em modo de simulação.

Scripts automatizados de diagnóstico.

Scripts de backup preparados.

Arquitetura completa do sistema.

Interface Android funcional.

Primeiro APK experimental.

Vehicle API com dados simulados.

Testes automatizados.

Repositório organizado.

Documentação técnica.

Plano de recuperação.

Checklist para a próxima conexão.

17. Ordem de execução

Prioridade 1: pesquisa de firmware, BSP e possibilidades reais de atualização do Android.

Prioridade 2: preparação das ferramentas de engenharia reversa.

Prioridade 3: preparação dos scripts de diagnóstico e backup.

Prioridade 4: desenvolvimento do 308 OS Toolkit.

Prioridade 5: arquitetura e desenvolvimento da interface Android.

Prioridade 6: desenvolvimento da Vehicle API e demais módulos simulados.

Prioridade 7: testes, documentação e consolidação.

18. Instrução final

Comece imediatamente.

Primeiro, analise os arquivos existentes, identifique o estado do projeto e crie o backlog de execução.

Depois, avance autonomamente pelas atividades que não dependem da central.

Não pare após apresentar um planejamento.

Implemente, pesquise, teste, documente e faça commits locais conforme o desenvolvimento avançar.

Quando encontrar uma atividade bloqueada pela ausência da central, registre o bloqueio e continue nas demais.

Mantenha o arquivo TASKS.md atualizado, permitindo que uma nova sessão do Claude Code consiga retomar o trabalho sem perder contexto.

Nosso objetivo é chegar à próxima conexão com o máximo possível do desenvolvimento e da engenharia já preparados.