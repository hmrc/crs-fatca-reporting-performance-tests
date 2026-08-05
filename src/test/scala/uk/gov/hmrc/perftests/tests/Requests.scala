/*
 * Copyright 2023 HM Revenue & Customs
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package uk.gov.hmrc.perftests.tests

import io.gatling.core.Predef.*
import io.gatling.core.action.builder.ActionBuilder
import io.gatling.core.check.CheckBuilder
import io.gatling.core.check.regex.RegexCheckType
import io.gatling.core.session.Expression
import io.gatling.core.session.el.*
import io.gatling.core.structure.ChainBuilder
import io.gatling.http.Predef.*
import io.gatling.http.request.builder.HttpRequestBuilder
import uk.gov.hmrc.performance.conf.ServicesConfiguration

import scala.concurrent.duration.DurationInt

object Requests extends ServicesConfiguration {

  val upscanTimer: Int  = 25
  val statusChecks: Int = 50
  val refreshes: Int    = 5

  val baseUrl: String     = baseUrlFor("crs-fatca-reporting-frontend")
  val baseUrlAuth: String = baseUrlFor("auth-frontend")
  val route: String       = "/report-for-crs-and-fatca/report"
  val authRoute: String   = "/auth-login-stub/gg-sign-in"
  val amazonUrlPattern    = """action="(.*?)""""

  def inputSelectionByName(name: String): Expression[String] = s"input[name='$name']"

  val getAuthLoginPage: HttpRequestBuilder =
    http("Get Auth login page")
      .get(baseUrlAuth + authRoute)
      .check(status.is(200))

  val postAuthLoginDetails: HttpRequestBuilder =
    http("Enter Auth login details")
      .post(baseUrlAuth + authRoute)
      .formParam("authorityId", "".el[String])
      .formParam("redirectionUrl", (baseUrl + route).el[String])
      .formParam("credentialStrength", "strong".el[String])
      .formParam("confidenceLevel", "50".el[String])
      .formParam("affinityGroup", "Organisation".el[String])
      .formParam("enrolment[0].name", "HMRC-FATCA-ORG".el[String])
      .formParam("enrolment[0].taxIdentifier[0].name", "FATCAID".el[String])
      .formParam("enrolment[0].taxIdentifier[0].value", "2009234567".el[String])
      .formParam("enrolment[0].state", "Activated".el[String])
      .check(status.is(303))
      .check(header("Location".el[String]).is(baseUrl + route).saveAs("LandingPage"))

  val getUploadPage: HttpRequestBuilder =
    http("Get Upload an XML file")
      .get(baseUrl + route + "/upload-file")
      .check(form("#uploadForm").saveAs("CRSFATCAUploadForm"))
      .check(saveFileUploadUrl)
      .check(status.is(200))

  val postCRSValidFileUpload: HttpRequestBuilder =
    http("Post a valid file Upload")
      .post("#{fileUploadAmazonUrl}".el[String])
      .asMultipartForm
      .form("#{CRSFATCAUploadForm}")
      .bodyPart(RawFileBodyPart("file", "data/valid-crs-slowresponseaccepted-xml.xml"))
      .check(status.is(303))
      .check(header("location".el[String]).saveAs("Status"))

  val postCRSLargeValidFileUpload: HttpRequestBuilder =
    http("Post a large valid file Upload")
      .post("#{fileUploadAmazonUrl}".el[String])
      .asMultipartForm
      .form("#{CRSFATCAUploadForm}")
      .bodyPart(RawFileBodyPart("file", "data/valid-crs-large-slowresponseaccepted-xml.xml"))
      .check(status.is(303))
      .check(header("location".el[String]).saveAs("Status"))

  val postFATCAValidFileUpload: HttpRequestBuilder =
    http("Post a valid file Upload")
      .post("#{fileUploadAmazonUrl}".el[String])
      .asMultipartForm
      .form("#{CRSFATCAUploadForm}")
      .bodyPart(RawFileBodyPart("file", "data/valid-fatca-elections-not-sent-slowresponseaccepted-xml.xml"))
      .check(status.is(303))
      .check(header("location".el[String]).saveAs("Status"))

  val postCRSInvalidSchemaFileUpload: HttpRequestBuilder =
    http("Post an Invalid Crs Schema error file upload")
      .post("#{fileUploadAmazonUrl}".el[String])
      .asMultipartForm
      .form("#{CRSFATCAUploadForm}")
      .bodyPart(RawFileBodyPart("file", "data/crs-schemaerrors.xml"))
      .check(status.is(303))
      .check(header("location".el[String]).saveAs("Status"))

  val postCRSInvalidBRFileUpload: HttpRequestBuilder =
    http("Post an Invalid Crs business rules file upload")
      .post("#{fileUploadAmazonUrl}".el[String])
      .asMultipartForm
      .form("#{CRSFATCAUploadForm}")
      .bodyPart(RawFileBodyPart("file", "data/valid-crs-rules-errors-slowresponserejected-xml.xml"))
      .check(status.is(303))
      .check(header("location".el[String]).saveAs("Status"))

  val getUploadIdStatus: HttpRequestBuilder =
    http("Get Status Page")
      .get("#{Status}".el[String])
      .check(status.is(303))
      .check(header("Location".el[String]).saveAs("validationRedirect"))

  val pollUntilValidated: List[ActionBuilder] =
    asLongAsDuring(
      session => session("validationRedirect").as[String].contains("status"),
      upscanTimer.seconds
    ) {
      exec(
        http("Poll Status")
          .get("#{Status}".el[String])
          .check(status.is(303))
          .check(header("Location".el[String]).saveAs("validationRedirect"))
          .silent
      ).pause(3.seconds)
    }.actionBuilders

  val getValidationRedirect: HttpRequestBuilder =
    http("Get Validation Redirect")
      .get((baseUrl + "#{validationRedirect}").el[String])
      .check(status.in(200, 303))
      .check(header("Location".el[String]).optional.saveAs("finalRedirect"))

  val getValidation: HttpRequestBuilder =
    http("Get Validation - Valid")
      .get(baseUrl + "/report-for-crs-and-fatca/file-validation")
      .check(status.is(303))
      .check(header("Location".el[String]).is(route + "/elections/report-elections").saveAs("ReportElections"))

  val getValidationSchemaErrors: HttpRequestBuilder =
    http("Get Validation - Invalid - Schema Errors")
      .get(baseUrl + "/report-for-crs-and-fatca/file-validation")
      .check(status.is(303))
      .check(header("Location".el[String]).is(route + "/problem/data-errors").saveAs("SchemaErrorsPage"))

  val getSchemaErrorPage: HttpRequestBuilder =
    http("get schema error page")
      .get(s"$baseUrl$route/problem/data-errors")
      .check(status.in(200))
      .check(bodyString.saveAs("errorPageBody"))

  val getReportElectionsPage: HttpRequestBuilder =
    http("Get Report Elections")
      .get((baseUrl + "#{ReportElections}").el[String])
      .check(status.is(200))
      .check(css(inputSelectionByName("csrfToken"), "value").saveAs("csrfToken"))

  val postReportElectionsYesPage: HttpRequestBuilder =
    http("post report elections-yes")
      .post((baseUrl + "#{ReportElections}").el[String])
      .formParam("csrfToken", "#{csrfToken}".el[String])
      .formParam("value", "true".el[String])
      .check(status.is(303))
      .check(header("Location".el[String]).is(route + "/elections/crs/contracts").saveAs("crsContracts"))

  val postFatcaReportElectionsYesPage: HttpRequestBuilder =
    http("post report elections-yes")
      .post((baseUrl + "#{ReportElections}").el[String])
      .formParam("csrfToken", "#{csrfToken}".el[String])
      .formParam("value", "true".el[String])
      .check(status.is(303))
      .check(
        header("Location".el[String])
          .is(route + "/elections/fatca/us-treasury-regulations")
          .saveAs("fatcaUSTreasuryRegulation")
      )

  val postReportElectionsNoPage: HttpRequestBuilder =
    http("post report elections-yes")
      .post((baseUrl + "#{ReportElections}").el[String])
      .formParam("csrfToken", "#{csrfToken}".el[String])
      .formParam("value", "false".el[String])
      .check(status.is(303))
      .check(header("Location".el[String]).is(route + "/check-your-file-details").saveAs("checkYourFileDetails"))

  val getElectionsCrsContractsPage: HttpRequestBuilder =
    http("Get CRS Contracts")
      .get((baseUrl + "#{crsContracts}").el[String])
      .check(status.is(200))
      .check(css(inputSelectionByName("csrfToken"), "value").saveAs("csrfToken"))

  val getUSTreasuryRegulationsPage: HttpRequestBuilder =
    http("Get US Treasury Regulations")
      .get((baseUrl + "#{fatcaUSTreasuryRegulation}").el[String])
      .check(status.is(200))
      .check(css(inputSelectionByName("csrfToken"), "value").saveAs("csrfToken"))

  val postElectionsCrsContractsPage: HttpRequestBuilder =
    http("post crs contracts-yes")
      .post((baseUrl + "#{crsContracts}").el[String])
      .formParam("csrfToken", "#{csrfToken}".el[String])
      .formParam("value", "true".el[String])
      .check(status.is(303))
      .check(header("Location".el[String]).is(route + "/elections/crs/dormant-accounts").saveAs("crsDormantAccounts"))

  val postUSTreasuryRegulationsPage: HttpRequestBuilder =
    http("Post FATCA US Treasury Regulations-yes")
      .post((baseUrl + "#{fatcaUSTreasuryRegulation}").el[String])
      .formParam("csrfToken", "#{csrfToken}".el[String])
      .formParam("value", "true".el[String])
      .check(status.is(303))
      .check(header("Location".el[String]).is(route + "/elections/fatca/thresholds").saveAs("fatcaThresholds"))

  val getElectionsCrsDormantAccountsPage: HttpRequestBuilder =
    http("Get CRS Dormant Accounts")
      .get((baseUrl + "#{crsDormantAccounts}").el[String])
      .check(status.is(200))
      .check(css(inputSelectionByName("csrfToken"), "value").saveAs("csrfToken"))

  val getFatcaThresholdsPage: HttpRequestBuilder =
    http("Get Fatca Thresholds page")
      .get((baseUrl + "#{fatcaThresholds}").el[String])
      .check(status.is(200))
      .check(css(inputSelectionByName("csrfToken"), "value").saveAs("csrfToken"))

  val postElectionsCrsDormantAccountsPage: HttpRequestBuilder =
    http("post crs dormant accounts-yes")
      .post((baseUrl + "#{crsDormantAccounts}").el[String])
      .formParam("csrfToken", "#{csrfToken}".el[String])
      .formParam("value", "true".el[String])
      .check(status.is(303))
      .check(header("Location".el[String]).is(route + "/elections/crs/thresholds").saveAs("crsThresholds"))

  val postFatcaThresholdsPage: HttpRequestBuilder =
    http("Get Fatca Thresholds - yes")
      .post((baseUrl + "#{fatcaThresholds}").el[String])
      .formParam("csrfToken", "#{csrfToken}".el[String])
      .formParam("value", "true".el[String])
      .check(status.is(303))
      .check(header("Location".el[String]).is(route + "/check-your-file-details").saveAs("checkYourFileDetails"))

  val getElectionsCrsThresholdsPage: HttpRequestBuilder =
    http("Get CRS Thresholds")
      .get((baseUrl + "#{crsThresholds}").el[String])
      .check(status.is(200))
      .check(css(inputSelectionByName("csrfToken"), "value").saveAs("csrfToken"))

  val postElectionsCrsThresholdsPage: HttpRequestBuilder =
    http("post crs thresholds-yes")
      .post((baseUrl + "#{crsThresholds}").el[String])
      .formParam("csrfToken", "#{csrfToken}".el[String])
      .formParam("value", "true".el[String])
      .check(status.is(303))
      .check(header("Location".el[String]).is(route + "/check-your-file-details").saveAs("checkYourFileDetails"))

  val getCheckYourFileDetailsPage: HttpRequestBuilder =
    http("Get Check Your File Details Page")
      .get((baseUrl + "#{checkYourFileDetails}").el[String])
      .check(status.is(200))

  val getSendYourFilePage: HttpRequestBuilder =
    http("Get Send Your File Page")
      .get(baseUrl + route + "/send-your-file")
      .check(css(inputSelectionByName("csrfToken"), "value").saveAs("csrfToken"))
      .check(status.is(200))

  val getElectionsNotSentPage: HttpRequestBuilder =
    http("Get Elections Not Sent Page")
      .get(baseUrl + route + "/problem/elections-not-sent")
      .check(css(inputSelectionByName("csrfToken"), "value").saveAs("csrfToken"))
      .check(status.is(200))

  val postSendYourFilePage: HttpRequestBuilder =
    http("Post send your file page")
      .post(baseUrl + route + "/send-your-file")
      .formParam("csrfToken", "#{csrfToken}".el[String])
      .check(status.is(303))
      .check(header("Location".el[String]).is(route + "/still-checking-your-file").saveAs("stillCheckingYourFile"))

  val postElectionsNotSentPage: HttpRequestBuilder =
    http("Post elections not set page")
      .post(baseUrl + route + "/problem/elections-not-sent")
      .formParam("csrfToken", "#{csrfToken}".el[String])
      .check(status.is(303))
      .check(header("Location".el[String]).is(route + "/still-checking-your-file").saveAs("stillCheckingYourFile"))

  val getSecondStatus: List[ActionBuilder] =
    repeat(statusChecks) {
      exec(
        http("check the status")
          .get(baseUrl + "/report-for-crs-and-fatca/check-status")
          .check(status.in(200, 204))
      )
        .pause(3)
    }.actionBuilders

  val getStillCheckingYourFilePage: HttpRequestBuilder =
    http("Get still checking your file page")
      .get(baseUrl + route + "/still-checking-your-file")
      .check(status.is(200))

  val refreshOnStillCheckingYourFilePage: List[ActionBuilder] =
    repeat(refreshes) {
      exec(
        http("get still checking your file page")
          .get(baseUrl + route + "/still-checking-your-file")
          .check(status.is(303))
      )
        .pause(1)
    }.actionBuilders

  val getFilePassedChecksPage: HttpRequestBuilder =
    http("Get file passed checks page")
      .get(baseUrl + route + "/file-passed-checks")
      .check(
        css("a#submit", "href")
          .transform(url => url.replaceAll("/report-for-crs-and-fatca/report/file-confirmation/", ""))
          .saveAs("uuid")
      )
      .check(status.is(200))

  val getFileFailedChecksPage: HttpRequestBuilder =
    http("Get file failed checks page")
      .get(baseUrl + route + "/file-failed-checks")
      .check(
        css("a#submit", "href")
          .transform(url => url.replaceAll("/report-for-crs-and-fatca/report/problem/rules-errors/", ""))
          .saveAs("uuid")
      )
      .check(status.is(200))

  val getBusinessRulesErrorsPage: HttpRequestBuilder =
    http("Get business rules errors page")
      .get((baseUrl + route + "/problem/rules-errors/" + "#{uuid}").el[String])
      .check(status.is(200))

  val getFileConfirmationPage: HttpRequestBuilder =
    http("Get file confirmation page")
      .get((baseUrl + route + "/file-confirmation/" + "#{uuid}").el[String])
      .check(status.is(200))

  def saveFileUploadUrl: CheckBuilder[RegexCheckType, String] =
    regex(_ => amazonUrlPattern).saveAs("fileUploadAmazonUrl")

  val pollingStatus: List[ActionBuilder] = {
    val pollRequest: ChainBuilder =
      asLongAsDuring(
        session => !session("status").asOption[Int].contains(200),
        upscanTimer.seconds
      ) {
        exec(
          http("poll status")
            .get(baseUrl + route + "/report/status")
            .check(status.is(303))
            .check(header("status".el[String]).saveAs("status"))
            .silent
        )
          .pause(5)

      }
    pollRequest.actionBuilders
  }
}
