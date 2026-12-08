from fastapi import FastAPI

app = FastAPI(title="Networked Neopixel Advisor API", description="API for LEDs on the local network", version="1.0.0")


@app.get("/ping")
def healthcheck():
    return {"Connected": True}

@app.post("/LEDS")
def control_leds(message: str):
    return {"LEDs": message}
