// Virtual Light Panel - optional ESP32 + AS7341 sensor firmware, v0.3.0
//
// Reads the ten AS7341 channels and sends one vlp-sensor/1 JSON line per
// reading over USB serial (115200 baud) and, when a phone or browser is
// connected, over Bluetooth Low Energy (Nordic UART Service).
//
// The AS7341 gives raw counts in relative units. It is not a calibrated
// spectrometer, and this firmware does not turn counts into irradiance.
// Hardware testing of this firmware is pending.
//
// Commands (one per line, over serial or BLE):
//   SET <gain 0-10> <atime 0-255> <astep 0-65534>   change the sensor settings
//   DARK                                            mark the next reading as a dark reference
//   START / STOP                                    start or stop sending readings
//   RATE <ms>                                       time between readings, 200 to 60000 ms
//   INFO                                            print the settings
//
// Libraries: Adafruit AS7341 (with Adafruit BusIO), and the BLE library of the
// ESP32 Arduino core. Board: any ESP32 with BLE (tested in CI as esp32:esp32:esp32).

#include <Arduino.h>
#include <Wire.h>
#include <Adafruit_AS7341.h>
#include <BLEDevice.h>
#include <BLEServer.h>
#include <BLEUtils.h>
#include <BLE2902.h>

static const char *FW_VERSION = "0.3.0";
static const char *DEVICE_NAME = "VLP-AS7341";

// Pins: the ESP32 default I2C pins. Change them here if your board differs.
static const int PIN_SDA = 21;
static const int PIN_SCL = 22;

// Nordic UART Service UUIDs. RX: phone writes commands; TX: sensor notifies lines.
#define NUS_SERVICE "6e400001-b5a3-f393-e0a9-e50e24dcca9e"
#define NUS_RX      "6e400002-b5a3-f393-e0a9-e50e24dcca9e"
#define NUS_TX      "6e400003-b5a3-f393-e0a9-e50e24dcca9e"

Adafruit_AS7341 as7341;
bool sensorOk = false;

uint8_t again = 4;      // 8x
uint8_t atime = 29;
uint16_t astep = 599;   // (29+1) x (599+1) x 2.78 us = 50.04 ms
uint32_t rateMs = 1000;
bool running = true;
bool darkNext = false;
uint32_t seq = 0;
uint32_t lastRead = 0;

BLECharacteristic *txChar = nullptr;
volatile bool bleConnected = false;
String bleBuf;
String serialBuf;
char pendingCmd[81];          // a command from BLE, run in loop()
volatile bool pendingReady = false;
portMUX_TYPE cmdMux = portMUX_INITIALIZER_UNLOCKED;

// Full-scale count for the current integration settings (datasheet: min(65535, (ATIME+1)(ASTEP+1))).
uint32_t fullScale() {
  uint32_t fs = (uint32_t)(atime + 1) * (uint32_t)(astep + 1);
  return fs > 65535 ? 65535 : fs;
}

void sendLine(const String &line) {
  Serial.println(line);
  if (bleConnected && txChar != nullptr) {
    // Send in chunks that fit the negotiated MTU; the app joins lines by '\n'.
    String s = line + "\n";
    const size_t chunk = 180;
    for (size_t i = 0; i < s.length(); i += chunk) {
      String part = s.substring(i, i + chunk);
      txChar->setValue((uint8_t *)part.c_str(), part.length());
      txChar->notify();
      delay(4);
    }
  }
}

void applySettings() {
  if (!sensorOk) return;
  as7341.setATIME(atime);
  as7341.setASTEP(astep);
  as7341.setGain((as7341_gain_t)again);
}

void info() {
  String s = "# VLP AS7341 sensor firmware ";
  s += FW_VERSION;
  s += sensorOk ? " | sensor OK" : " | SENSOR NOT FOUND, check wiring";
  s += " | again " + String(again) + " atime " + String(atime) + " astep " + String(astep);
  s += " | integration " + String((atime + 1) * (astep + 1) * 2.78 / 1000.0, 2) + " ms";
  s += " | rate " + String(rateMs) + " ms | " + (running ? "running" : "stopped");
  sendLine(s);
}

void handleCommand(String cmd) {
  cmd.trim();
  if (cmd.length() == 0) return;
  String up = cmd;
  up.toUpperCase();
  if (up.startsWith("SET")) {
    long g = -1, at = -1, as = -1;
    if (sscanf(cmd.c_str() + 3, "%ld %ld %ld", &g, &at, &as) == 3 && g >= 0 && g <= 10 && at >= 0 && at <= 255 && as >= 0 && as <= 65534) {
      again = (uint8_t)g; atime = (uint8_t)at; astep = (uint16_t)as;
      applySettings();
      info();
    } else {
      sendLine("# SET needs: SET <gain 0-10> <atime 0-255> <astep 0-65534>");
    }
  } else if (up == "DARK") {
    darkNext = true;
    sendLine("# next reading is a dark reference: cover the sensor");
  } else if (up == "START") {
    running = true; info();
  } else if (up == "STOP") {
    running = false; info();
  } else if (up.startsWith("RATE")) {
    long r = atol(cmd.c_str() + 4);
    if (r >= 200 && r <= 60000) { rateMs = (uint32_t)r; info(); } else sendLine("# RATE needs 200 to 60000 ms");
  } else if (up == "INFO") {
    info();
  } else {
    sendLine("# unknown command: " + cmd);
  }
}

class ServerCb : public BLEServerCallbacks {
  void onConnect(BLEServer *) override { bleConnected = true; }
  void onDisconnect(BLEServer *s) override { bleConnected = false; s->getAdvertising()->start(); }
};

class RxCb : public BLECharacteristicCallbacks {
  void onWrite(BLECharacteristic *c) override {
    String v = String(c->getValue().c_str());
    for (size_t i = 0; i < v.length(); i++) {
      char ch = v[i];
      if (ch == '\n' || ch == '\r') {
        if (bleBuf.length()) {
          portENTER_CRITICAL(&cmdMux);
          strncpy(pendingCmd, bleBuf.c_str(), 80); pendingCmd[80] = 0; pendingReady = true;
          portEXIT_CRITICAL(&cmdMux);
          bleBuf = "";
        }
      } else if (bleBuf.length() < 80) bleBuf += ch;
    }
  }
};

void setupBle() {
  BLEDevice::init(DEVICE_NAME);
  BLEServer *server = BLEDevice::createServer();
  server->setCallbacks(new ServerCb());
  BLEService *svc = server->createService(NUS_SERVICE);
  txChar = svc->createCharacteristic(NUS_TX, BLECharacteristic::PROPERTY_NOTIFY);
  txChar->addDescriptor(new BLE2902());
  BLECharacteristic *rx = svc->createCharacteristic(NUS_RX, BLECharacteristic::PROPERTY_WRITE | BLECharacteristic::PROPERTY_WRITE_NR);
  rx->setCallbacks(new RxCb());
  svc->start();
  BLEAdvertising *adv = BLEDevice::getAdvertising();
  adv->addServiceUUID(NUS_SERVICE);
  adv->setScanResponse(true);
  BLEDevice::startAdvertising();
}

void readAndSend() {
  uint16_t r[12];
  if (!as7341.readAllChannels(r)) { sendLine("# read failed"); return; }
  // Adafruit order: F1 F2 F3 F4 Clear NIR (first pass), F5 F6 F7 F8 Clear NIR (second pass).
  const uint16_t F[8] = { r[0], r[1], r[2], r[3], r[6], r[7], r[8], r[9] };
  const uint16_t clearC = r[10], nir = r[11];
  const uint32_t fs = fullScale();
  bool sat = clearC >= fs || nir >= fs;
  for (int i = 0; i < 8; i++) if (F[i] >= fs) sat = true;
  bool dark = darkNext;
  darkNext = false;
  String s = "{\"schema\":\"vlp-sensor/1\",\"device\":\"esp32-as7341\",\"fw\":\"";
  s += FW_VERSION;
  s += "\",\"sensor\":\"AS7341\",\"seq\":" + String(++seq);
  s += ",\"t_ms\":" + String(millis());
  s += ",\"again\":" + String(again) + ",\"atime\":" + String(atime) + ",\"astep\":" + String(astep);
  s += ",\"dark\":"; s += dark ? "true" : "false";
  s += ",\"counts\":{";
  for (int i = 0; i < 8; i++) { s += "\"F" + String(i + 1) + "\":" + String(F[i]) + ","; }
  s += "\"Clear\":" + String(clearC) + ",\"NIR\":" + String(nir) + "}";
  s += ",\"saturated\":"; s += sat ? "true" : "false";
  s += "}";
  sendLine(s);
}

void setup() {
  Serial.begin(115200);
  delay(200);
  Wire.begin(PIN_SDA, PIN_SCL);
  sensorOk = as7341.begin(AS7341_I2CADDR_DEFAULT, &Wire);
  applySettings();
  if (sensorOk) as7341.enableLED(false);   // the on-board LED, if any, stays off
  setupBle();
  info();
}

void loop() {
  while (Serial.available()) {
    char ch = (char)Serial.read();
    if (ch == '\n' || ch == '\r') { if (serialBuf.length()) { handleCommand(serialBuf); serialBuf = ""; } }
    else if (serialBuf.length() < 80) serialBuf += ch;
  }
  char cmd[81];
  bool have = false;
  portENTER_CRITICAL(&cmdMux);
  if (pendingReady) { memcpy(cmd, pendingCmd, sizeof cmd); pendingReady = false; have = true; }
  portEXIT_CRITICAL(&cmdMux);
  if (have) handleCommand(String(cmd));
  if (running && sensorOk && millis() - lastRead >= rateMs) {
    lastRead = millis();
    readAndSend();
  }
  if (!sensorOk && millis() - lastRead >= 5000) { lastRead = millis(); info(); }
  delay(5);
}
