# MOVORA benchmark results

Fill this in from real devices. **Nothing in this repository is a measured speed**: the README makes no speed claim until a
row below has been filled in from the app's own Benchmark screen (Settings → Benchmark → Copy CSV).

How to measure: on two phones, open Settings → Benchmark. Send the generated test file with each combination of
*Parallel streams* and *Chunk size* from Settings, keep both screens on, and note the measured MB/s the Transfer screen and the
Results list show. Run the storage and encryption tests on each phone too.

## Devices

| Label | Model | Android | Role in the tests | Storage mode (DIRECT / STAGED) |
|---|---|---|---|---|
| A |  |  | sender |  |
| B |  |  | receiver |  |

## Local tests (one phone)

| Device | Storage write MB/s | Storage read MB/s | TLS_AES_128_GCM_SHA256 MB/s | TLS_AES_256_GCM_SHA384 MB/s | TLS_CHACHA20_POLY1305_SHA256 MB/s |
|---|---|---|---|---|---|
| A |  |  |  |  |  |
| B |  |  |  |  |  |

The encryption numbers are a processor limit over loopback, not Wi-Fi speed.

## Phone-to-phone (full pipeline)

| Sender → receiver | Band | Streams | Chunk MiB | Screen on? | Size MB | MB/s (measured) | Notes |
|---|---|---|---|---|---|---|---|
| A → B | 5 GHz | 1 | 1 |  |  |  |  |
| A → B | 5 GHz | 2 | 4 |  |  |  |  |
| A → B | 5 GHz | 4 | 8 |  |  |  |  |

## What limited the speed

Compare the rows: if the encryption number is close to the phone-to-phone number, the processor is the limit; if the storage
write number is close, storage is; if both are far higher, Wi-Fi (band, distance, interference) is.

## Defaults decision

Record here which streams and chunk size measured best, and change `TransferSettings.DEFAULT_STREAMS` / `DEFAULT_CHUNK_BYTES`
only from these results.
