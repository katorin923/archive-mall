"""Run offline with python -m unittest test_search. No model or database required."""
import io
import json
import os
import unittest
from types import SimpleNamespace
from unittest.mock import patch


class SearchTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        with patch.dict(os.environ, MALL_INVENTORY_MODE="sql", DEEPSEEK_API_KEY="x"):
            from services import conversation, product_tools
        cls.dialog = conversation
        cls.tools = product_tools

    def test_price_and_name(self):
        data = {"total": 3, "items": [
            {"name": "小键盘", "price": 79}, {"name": "键盘", "price": 389},
            {"name": "游戏手柄", "price": 149},
        ]}
        with patch.object(self.tools, "urlopen", return_value=io.BytesIO(json.dumps(data).encode())):
            result = self.tools.search_products("键盘", max_price=300)
        self.assertEqual(result, {"total": 1, "count": 1, "items": [data["items"][0]]})

    def test_invalid_interval(self):
        with self.assertRaises(ValueError):
            self.tools.search_products("键盘", min_price=300, max_price=200)

    def test_call_and_reply(self):
        function = SimpleNamespace(name="search_products", arguments='{"keyword":"键盘"}')
        call = SimpleNamespace(function=function, id="example")
        answers = [SimpleNamespace(tool_calls=[call]), SimpleNamespace(tool_calls=[], content="无结果")]
        with patch.dict(self.dialog.ALLOWED_TOOLS, search_products=lambda **kw: {"items": []}), \
             patch.object(self.dialog, "call_deepseek", side_effect=answers) as model:
            self.assertEqual(self.dialog.ask("有键盘吗？"), "无结果")
            result = model.call_args.args[0][-1]
            self.assertEqual(result["tool_call_id"], "example")
            self.assertEqual(json.loads(result["content"]), {"items": []})
