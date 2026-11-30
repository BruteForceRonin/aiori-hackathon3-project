from unittest import TestCase
from unittest.mock import patch

from dialog_answer import answer_dialog


class DialogAnswerTest(TestCase):
    def test_contract_and_audit(self):
        facts = {
            "request_id": "order-id", "order_status": "COMPLETED",
            "item": "washers", "quantity": 3, "effect_count": 1,
        }
        with (
            patch("dialog_answer.order_request_exists") as exists,
            patch("dialog_answer.lookup_dialog") as lookup,
            patch("dialog_answer.generate_text") as generate,
            patch("dialog_answer.record_answer") as audit,
        ):
            for question in ("  ", "x" * 301):
                self.assertEqual(answer_dialog("dialog", question, "ask-id")["code"], "INVALID_QUESTION")
            exists.assert_not_called()

            exists.return_value = True
            self.assertEqual(answer_dialog("dialog", "How many?", "order-id")["code"], "ID_CONFLICT")
            lookup.assert_not_called()

            exists.return_value = False
            lookup.return_value = None
            self.assertEqual(answer_dialog("missing", "How many?", "ask-id")["status"], "NOT_FOUND")
            generate.assert_not_called()

            lookup.return_value = {"facts": facts, "result": None}
            generate.side_effect = RuntimeError("model unavailable")
            self.assertEqual(answer_dialog("dialog", "How many?", "ask-id")["code"], "MODEL_FAILURE")
            audit.assert_not_called()

            generate.side_effect = None
            generate.return_value = ("gemini", "The order was for 3 washers.")
            response = answer_dialog("dialog", "How many?", "ask-id")
            self.assertEqual(response, {
                "status": "ANSWERED", "answer": "The order was for 3 washers.", "facts": facts,
            })
            self.assertIn('"quantity": 3', generate.call_args.args[0])
            audit.assert_called_once_with("dialog", "ask-id")
