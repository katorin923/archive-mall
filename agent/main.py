import uvicorn
from fastapi import FastAPI, HTTPException
from openai import APIError
from pydantic import BaseModel, Field
import services.conversation
if __package__:
    from .services.deepseek_client import call_deepseek
else:
    from services.deepseek_client import call_deepseek

app = FastAPI(title="DeepSeek 聊天服务")


class ChatRequest(BaseModel):
    message: str = Field(min_length=1, pattern=r"\S")


class ChatReply(BaseModel):
    reply: str


@app.post("/chat")
def chat(request: ChatRequest) -> ChatReply:
    try:
        answer = services.conversation.ask(request.message)
    except APIError as exc:
        raise HTTPException(502, "DeepSeek 请求失败。") from exc
    if not answer.strip():
        raise HTTPException(502, "DeepSeek 未返回回答正文。")
    return ChatReply(reply=answer)


if __name__ == "__main__":
    uvicorn.run(app, host="127.0.0.1", port=8000)
