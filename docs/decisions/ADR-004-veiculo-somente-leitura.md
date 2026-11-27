# ADR-004 — Vehicle API somente leitura

**Contexto.** Os dados do carro passam por uma caixa CAN, pelo MCU e por serviços NWD com protocolo desconhecido. A instrução exige que o computador de bordo seja somente leitura e proíbe inventar protocolos.

**Decisão.** Contrato único em `vehicle-api/vehicle_api.json`, com implementações Java e Python. A interface `VehicleProvider` não tem nenhum método de escrita. Providers: simulado (ativo), OBD-II (decodificador SAE J1979 testado, sem conexão) e NWD (BLOQUEADO, retorna null). A paridade entre Java e Python é testada.

**Consequências.** A UI está pronta para dados reais sem mudança. O provider NWD só pode ser implementado com evidências do nwd-re e um novo ADR. Escrita (EQ do amp, por exemplo) exigiria uma interface separada e uma ADR própria.

**Revisitar quando:** o NWD_REVERSE_ENGINEERING.md tiver interfaces confirmadas.
