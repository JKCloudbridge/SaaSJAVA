// A small custom page with both buttons: it asks the organization's own service for a price, and, on a record page, asks
// the platform to offer the person to submit the record for approval. Upload this file under Setup, Tabs, then make a
// custom page and a tab for it. The platform draws it in a sandboxed frame; it can reach only the platform's own API and
// the two things below. All text is written with textContent, never as markup.
platform.ready.then(function (context) {
  var body = document.body;
  body.textContent = "";

  var heading = document.createElement("h2");
  heading.textContent = "Quote";

  var count = document.createElement("input");
  count.type = "number";
  count.min = "1";
  count.value = "3";
  count.setAttribute("aria-label", "Number of items");

  var calculate = document.createElement("button");
  calculate.type = "button";
  calculate.textContent = "Calculate";

  var result = document.createElement("p");
  result.setAttribute("role", "status");

  calculate.addEventListener("click", function () {
    result.textContent = "Calculating...";
    // The platform signs the call and sends it to your service; the browser never contacts it. The person is named to
    // your service by the platform, not by this script.
    platform.service("/quotes/calculate", { sku: "A", count: Number(count.value) }).then(
      function (answer) {
        // answer = { status, answer, requestId, callId }. A 4xx is your service's own refusal of the input.
        result.textContent = answer.status === 200 ? "Total: " + answer.answer.total : "Your service said no (" + answer.status + ").";
      },
      function (error) {
        // error.message is the platform's sentence. error.fields.reason is a stable key; error.fields.outcome is
        // "unknown" when your service may have done the work (a time-out), "not_done" when it certainly did not.
        var outcome = error.fields && error.fields.outcome && error.fields.outcome[0];
        result.textContent = error.message + (outcome === "unknown" ? " Check before you try again." : "");
      }
    );
  });

  body.append(heading, count, calculate, result);

  // Only on a record page: context.record is { object, id }. On an application tab there is none.
  if (context.record) {
    var submit = document.createElement("button");
    submit.type = "button";
    submit.textContent = "Submit for approval";
    var outcome = document.createElement("p");
    outcome.setAttribute("role", "status");
    submit.addEventListener("click", function () {
      // The platform opens its own box with the record's title and the process; this page only names the record. The
      // answer is "submitted", "cancelled" or "refused" (with the platform's words).
      platform.submitForApproval({ object: context.record.object, record: context.record.id }).then(function (answer) {
        outcome.textContent = answer.outcome === "refused" ? answer.message : answer.outcome;
      });
    });
    body.append(submit, outcome);
  }
});
