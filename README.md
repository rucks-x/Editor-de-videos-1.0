# Vagabundo Editor — editor de vídeo nativo para Android

Editor de vídeo **nativo** (Kotlin + Jetpack Compose + Android Media3), offline, sem marca-d'água,
para celulares e tablets Android 8.0+. Compilado automaticamente pelo **GitHub Actions** — não é
preciso ter o Android Studio instalado.

> **Etapa 1 de um desenvolvimento em etapas.** Esta entrega é um app completo e utilizável
> (importar → editar → pré-visualizar → exportar), com arquitetura modular pronta para as próximas
> etapas. Veja [Recursos implementados](#recursos-implementados) e [Limitações](#limitações-e-próximas-etapas).

---

## 1. Como gerar o APK sem Android Studio (GitHub Actions)

1. Crie uma conta em <https://github.com> (se ainda não tiver).
2. Clique em **New repository**, dê um nome (ex.: `VideoEditorAndroid`) e crie o repositório **vazio**
   (sem README).
3. Envie o projeto (escolha **uma** das opções):

   **Opção A — pelo navegador (mais simples)**
   - Descompacte o `.zip` no computador.
   - No repositório vazio, clique em **uploading an existing file**.
   - Arraste **todo o conteúdo** da pasta `VideoEditorAndroid` (inclusive a pasta `.github`;
     no Windows/macOS ative a exibição de arquivos ocultos) e clique em **Commit changes**.

   **Opção B — pelo terminal (Git)**
   ```bash
   cd VideoEditorAndroid
   git init
   git add .
   git commit -m "Primeira versão"
   git branch -M main
   git remote add origin https://github.com/SEU_USUARIO/VideoEditorAndroid.git
   git push -u origin main
   ```
4. Abra a aba **Actions** do repositório. A compilação **Build APK** começa sozinha a cada envio
   para `main` (ou clique em **Run workflow** para iniciar manualmente).
5. Ao terminar (≈ 8–15 min na primeira vez), abra a execução e baixe o artefato
   **vagabundo-editor-…**. Ele contém:
   - `app-debug.apk` — versão de testes (instala ao lado da versão final);
   - `app-release.apk` — versão otimizada (R8) e assinada;
   - `app-release.aab` — pacote para a Google Play Store.
6. Copie o APK para o celular e toque nele para instalar (permita "instalar apps desconhecidos").

### Publicar no GitHub Releases
Em **Releases › Draft a new release**, crie uma tag (ex.: `v1.0.0`) e publique. O workflow compila
e anexa os três arquivos à release automaticamente.

## 2. Assinatura digital própria (recomendado)

Sem configuração, o `app-release.apk` é assinado com a chave de **debug** (instala normalmente, mas
não serve para a Play Store e não permite atualizar um app assinado com outra chave).
Para usar sua própria chave — **que nunca vai para o repositório**:

1. Gere a chave (uma única vez; requer Java instalado, ou use o Cloud Shell do Google/GitHub Codespaces):
   ```bash
   keytool -genkeypair -v -keystore release.jks -alias vagabundo \
     -keyalg RSA -keysize 4096 -validity 10000
   ```
2. Converta para Base64:
   ```bash
   base64 -w0 release.jks > release.jks.b64      # Linux
   base64 -i release.jks -o release.jks.b64      # macOS
   ```
   No Windows (PowerShell): `[Convert]::ToBase64String([IO.File]::ReadAllBytes("release.jks")) > release.jks.b64`
3. No GitHub: **Settings › Secrets and variables › Actions › New repository secret** e crie:

   | Secret | Valor |
   |---|---|
   | `SIGNING_KEYSTORE_BASE64` | conteúdo do arquivo `release.jks.b64` |
   | `SIGNING_STORE_PASSWORD` | senha do keystore |
   | `SIGNING_KEY_ALIAS` | `vagabundo` (o alias usado acima) |
   | `SIGNING_KEY_PASSWORD` | senha da chave |

4. Guarde `release.jks` e as senhas em local seguro. **Perder a chave impede atualizar o app.**

## 3. Compilar localmente (opcional)

Requer JDK 17 e Android SDK (platform 35).
```bash
./gradlew :core:test testDebugUnitTest   # testes
./gradlew assembleDebug                  # app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleRelease bundleRelease  # APK release + AAB
./gradlew connectedDebugAndroidTest      # testes instrumentados (aparelho/emulador conectado)
```

---

## Recursos implementados

**Interface (Compose, tema próprio claro/escuro)**
- Tela inicial com projetos recentes (miniatura, duração, data), criar/renomear/duplicar/excluir.
- Editor com prévia, linha do tempo multifaixas, barra inferior de ferramentas contextual
  (muda conforme o item selecionado), painéis de propriedades, desfazer/refazer, exportar.
- Retrato e paisagem (layout lado a lado em paisagem/tablets), adaptação a qualquer tamanho de tela.
- Gestos: arrastar a linha do tempo para navegar, **pinça com dois dedos para zoom**, toque para
  selecionar, **toque longo + arrastar** para reordenar clipes e mover textos, alças para cortar,
  arrastar o texto diretamente sobre a prévia.
- Configurações: tema, qualidade da prévia, proxies, padrões de exportação, informações do aparelho.
- Tela de abertura (SplashScreen API) e ícone adaptativo (com ícone temático monocromático).

**Motor de edição (Media3 Transformer / CompositionPlayer, OpenGL ES, MediaCodec)**
- Edição **não destrutiva**: o projeto guarda apenas referências e parâmetros; os originais nunca
  são alterados.
- **Prévia em tempo real usando o mesmo grafo de efeitos da exportação** — o que você vê é o que é
  exportado (muda só a resolução).
- Faixa de vídeo/imagens + faixa de textos/legendas + faixa de música (mixagem de várias fontes de áudio).
- Dividir na agulha, cortar início/fim (alças ou até a agulha), duplicar, excluir, reordenar.
- Velocidade 0,25×–4× com áudio sincronizado.
- Volume por clipe (0–200 %), mudo; música com volume, recorte e repetição até o fim do vídeo.
- Correção de cor: brilho, contraste, saturação, matiz, luminosidade (GPU).
- 8 filtros com intensidade (P&B, Sépia, Vintage, Frio, Quente, Drama, Desbotado, Negativo).
- Transformar: escala, posição, rotação, "Ajustar/Preencher".
- **Animações por quadros-chave** (escala, posição, rotação) com interpolação suave.
- Transições: fade preto, fade branco, zoom, deslizar; duração ajustável; aplicar a todas.
- Textos com fonte, cor, fundo, negrito, posição, fade; **legendas**: importar e exportar `.srt`.
- Proporções 16:9, 9:16, 1:1, 4:5, 4:3, 21:9.
- Fotos como clipes (duração ajustável).
- Vídeos HDR são convertidos para SDR automaticamente para manter efeitos consistentes.

**Inteligência local (offline)**
- **Detecção automática de cenas** com divisão do clipe (análise de histogramas de luminância/cor).
- **Cor automática** (nivelamento de brilho/contraste/saturação).

**Exportação**
- 360p, 480p, 720p, 1080p, 1440p, 4K, 8K (habilitados conforme o codificador do aparelho) e
  resolução personalizada; proporção, FPS (24–60), codec (H.264, H.265, AV1 quando disponível),
  bitrate automático ou manual, compressão VBR/CBR, áudio AAC 96–320 kbps, nome do arquivo e destino
  (Galeria › Filmes › VagabundoEditor ou local escolhido).
- Serviço em primeiro plano com **notificação de progresso, botão cancelar**, tratamento de falhas
  com mensagens claras, compartilhar/abrir o resultado. **Sem marca-d'água.**

**Desempenho e confiabilidade**
- Nada é carregado inteiro na RAM: decodificação em fluxo (MediaCodec), miniaturas reduzidas em
  cache LRU limitado a 1/16 da memória do app, liberado em `onTrimMemory`.
- **Arquivos proxy** (540p) para vídeos pesados — usados só na prévia.
- Qualidade da prévia ajustável (360/540/720p), escolhida automaticamente pela RAM do aparelho.
- Processamento pesado fora da thread principal (coroutines / threads internas do Media3).
- Aceleração por hardware via MediaCodec/OpenGL ES; detecção de codificadores e tamanhos suportados.
- **Salvamento automático** (Room) a cada alteração e **recuperação após encerramento inesperado**.
- Prévia liberada ao sair do editor (libera decodificadores para a exportação).

**Android**
- minSdk 26 (Android 8.0), target/compile SDK 35. Sem código nativo: roda em ARM64-v8a, ARMv7 e x86.
- Seletor de mídia do sistema (Photo Picker) e de arquivos (SAF) — nenhuma permissão de leitura
  de armazenamento é necessária. Permissões pedidas só quando usadas (notificações; armazenamento
  apenas no Android ≤ 9).

## Estrutura

```
VideoEditorAndroid/
├── .github/workflows/build-apk.yml   CI: testes, APK debug/release, AAB, artefatos, Releases
├── app/                     Activity, navegação, início, configurações, exportação (serviço)
├── core/                    Modelo do projeto, operações puras, histórico, quadros-chave, SRT (Kotlin puro + testes)
├── storage/                 Room (projetos), JSON do projeto, preferências, recuperação
├── renderer/                Composition Media3, prévia (CompositionPlayer), exportação, proxies, miniaturas, capacidades
├── effects/                 Correção de cor e filtros (GPU)
├── transitions/             Aparência das transições
├── audio/                   Volume e velocidade de áudio
├── timeline/                Linha do tempo multifaixas (Compose)
├── editor/                  Tela do editor, painéis e ViewModel
└── artificial-intelligence/ Detecção de cenas e cor automática (local)
```

## Testes

- **Unitários (rodam no GitHub Actions):** operações de edição (dividir, cortar, mover, velocidade,
  textos, música), transições, quadros-chave, desfazer/refazer, SRT, JSON do projeto, bitrate/tamanho
  de exportação, análise de cenas.
- **Instrumentado:** salvar/carregar/excluir projeto no Room (`connectedDebugAndroidTest`).
- Os itens que dependem de um aparelho real (instalação, reprodução, exportação, consumo de memória,
  estabilidade) devem ser verificados no celular — veja o roteiro abaixo.

### Roteiro de teste no aparelho (≈ 10 min)
1. Instalar o APK e abrir → tela inicial.
2. Novo projeto 9:16 → **Mídia** → escolher 2 vídeos e 1 foto.
3. Tocar ▶ e arrastar a linha do tempo; pinçar para zoom.
4. Posicionar a agulha → **Dividir**; selecionar um trecho → **Excluir**; segurar e arrastar para reordenar.
5. Clipe → **Filtros** (Sépia) e **Ajustes**; **Velocidade** 2×; **Transformar** + quadro-chave.
6. Botão entre clipes → transição **Fade preto**.
7. **Áudio** → Adicionar música; **Texto** → Adicionar texto e arrastá-lo na prévia.
8. Fechar o app pela lista de recentes e reabrir → o projeto continua salvo.
9. **Exportar** 1080p → acompanhar a notificação → abrir na Galeria.

## Limitações e próximas etapas

Esta etapa foi escrita sem acesso a um compilador Android (o ambiente de desenvolvimento não tinha
o Android SDK). As partes em Kotlin puro foram compiladas e testadas; as APIs do Media3 usadas foram
conferidas no código-fonte da versão 1.5.1. **A primeira compilação real acontece no GitHub Actions** —
se aparecer algum erro, envie o log da aba Actions para correção.

Ainda não implementado (próximas etapas):
- **Etapa 2 — camadas:** sobreposição de vídeo (picture-in-picture), **Chroma Key** e **máscaras**
  (exigem composição de múltiplas faixas de vídeo com shaders próprios).
- Transições com sobreposição real entre clipes (dissolve cruzado); hoje as transições acontecem
  na emenda (fade/zoom/deslize).
- Gravação de narração, fade de áudio, forma de onda na faixa de áudio, música começando no meio do vídeo.
- **IA avançada** com LiteRT/ONNX Runtime: legendas automáticas por voz, remoção de fundo,
  reenquadramento inteligente. (A detecção de cenas e a cor automática desta etapa já são locais.)
- Formatos além de MP4 (o muxer do Media3 grava MP4); FPS de saída não ultrapassa o da origem.
- FFmpeg e OpenCV não foram incluídos: Media3/MediaCodec/OpenGL cobrem esta etapa com APKs menores
  e licença mais simples (FFmpeg com codecs GPL complica a distribuição).
- Proxies são gerados sob demanda (botão **Proxy**), não automaticamente.

## Licença

MIT — veja [LICENSE](LICENSE). Dependências: AndroidX/Jetpack, Media3, Room (Apache 2.0),
Kotlin (Apache 2.0), Guava (Apache 2.0).
