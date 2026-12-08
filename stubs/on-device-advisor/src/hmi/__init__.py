from fastapi import FastAPI

app = FastAPI(title="On-Device Advisor API", description="API for controlling display and LEDs on the device", version="1.0.0")


@app.get("/ping")
def healthcheck():
    return {"Connected": True}


@app.post("/DISPLAY")
def display_message(message: str):
    return {"Displayed": message}

@app.post("/LEDS")
def control_leds(message: str):
    return {"LEDs": message}
