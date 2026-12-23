# Optional ESP32 + AS7341 sensor

This firmware turns an ESP32 board and an AS7341 colour sensor into a small
spectral sensor for the Virtual Light Panel. It is optional: every workflow in
the app works with manual entry.

Status: the firmware compiles in CI (workflow "Firmware"). It has not been
tested on hardware yet.

## What it is and is not

- The AS7341 has eight visible channels (F1 to F8, centred near 415, 445, 480,
  515, 555, 590, 630 and 680 nm), a Clear channel and a NIR channel.
- It gives raw ADC counts in relative units. It is not a calibrated
  spectrometer. The app records its readings as uncalibrated, keeps the raw
  counts, and never turns them into irradiance, lux or melanopic EDI.
- The app can subtract a dark reading and divide by gain and integration time
  ("basic counts"). These are still relative units.

## Parts

- An ESP32 board with Bluetooth Low Energy (for example an ESP32 DevKit).
- An AS7341 breakout board with I2C (for example Adafruit product 4698).
- Four jumper wires and a USB cable.

## Wiring

| AS7341 breakout | ESP32 |
|---|---|
| VIN | 3V3 |
| GND | GND |
| SDA | GPIO 21 |
| SCL | GPIO 22 |

If your board uses other I2C pins, change `PIN_SDA` and `PIN_SCL` at the top of
`vlp-as7341/vlp-as7341.ino`. Keep the wires short. The sensor faces the screen;
put it at the measurement distance, at the centre of the screen, facing the
screen squarely, and record the distance and orientation in the app.

## Building and flashing

With arduino-cli (the same steps as CI):

```
arduino-cli config add board_manager.additional_urls https://espressif.github.io/arduino-esp32/package_esp32_index.json
arduino-cli core update-index
arduino-cli core install esp32:esp32@3.1.1
arduino-cli lib install "Adafruit AS7341"
arduino-cli compile --fqbn esp32:esp32:esp32 firmware/vlp-as7341
arduino-cli upload --fqbn esp32:esp32:esp32 -p /dev/ttyUSB0 firmware/vlp-as7341
```

## Data format

One JSON object per line, schema `vlp-sensor/1`
(`data/schemas/sensor-packet.schema.json`), over USB serial at 115200 baud
and as notifications on the Nordic UART Service over Bluetooth:

```
{"schema":"vlp-sensor/1","device":"esp32-as7341","fw":"0.3.0","sensor":"AS7341","seq":2,"t_ms":2000,"again":4,"atime":29,"astep":599,"dark":false,"counts":{"F1":210,"F2":1830,"F3":2410,"F4":1320,"F5":1760,"F6":1650,"F7":1420,"F8":560,"Clear":9120,"NIR":140},"saturated":false}
```

Lines starting with `#` are status messages; the app ignores them.

- `again` is the gain step: 0 = 0.5×, 1 = 1×, 2 = 2× … 10 = 512×.
- Integration time = (ATIME + 1) × (ASTEP + 1) × 2.78 µs. The defaults
  (ATIME 29, ASTEP 599) give 50.04 ms.
- Full scale = min(65535, (ATIME + 1) × (ASTEP + 1)). `saturated` is true when
  any channel reaches it; lower the gain if it does.
- `seq` increases by one per reading; a gap means a reading was lost.

## Commands

Send one per line over serial or Bluetooth (the app's Sensor tab sends SET and
DARK):

| Command | Effect |
|---|---|
| `SET <gain 0-10> <atime 0-255> <astep 0-65534>` | Change gain and integration time |
| `DARK` | Mark the next reading as a dark reference (cover the sensor or turn the screen off first) |
| `START` / `STOP` | Start or stop sending readings |
| `RATE <ms>` | Time between readings, 200 to 60000 ms (default 1000) |
| `INFO` | Print the settings |

## Connecting

- Web app: Calibration, Sensor. USB serial needs a browser with Web Serial
  (Chrome or Edge on a computer). Bluetooth needs Web Bluetooth. Firefox and
  Safari support neither; use a sensor log file instead.
- Android app: Calibration, Sensor, "Connect over Bluetooth". The app asks for
  the Nearby devices permission. USB serial is not supported in the Android
  app.
- Either app: "Import a sensor log" reads a `.jsonl` file of these lines, for
  example captured with `arduino-cli monitor -p /dev/ttyUSB0 -c baudrate=115200 > log.jsonl`.
